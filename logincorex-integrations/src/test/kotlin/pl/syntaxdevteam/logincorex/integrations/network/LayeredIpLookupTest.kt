package pl.syntaxdevteam.logincorex.integrations.network

import pl.syntaxdevteam.logincorex.security.executor.BoundedTaskExecutor
import java.net.InetAddress
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.*
import kotlin.test.*

class LayeredIpLookupTest {
    private class TestClock : Clock() {
        @Volatile var now: Instant = Instant.parse("2026-12-23T12:00:00Z")
        override fun instant() = now
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
    }
    private val clock = TestClock()
    private val directory: Path = Files.createTempDirectory("layered-ip")
    private val file = directory.resolve("ip-cache.json")
    private val calls = AtomicInteger()
    private val warnings = mutableListOf<String>()
    private val summaries = mutableListOf<String>()
    private val clean = IpIntelligence(false, false, false, "PL", "AS1", city = "Gdansk", confidence = 90)
    private val home = ip("8.8.8.8")
    private val torExit = ip("9.9.9.9")
    private val vpnExit = ip("1.1.1.1")
    private fun ip(text: String): InetAddress = InetAddress.getByName(text)
    private fun cacheFile(size: Int = 10) = IpCacheFile(file, clock, size, warnings::add)

    private fun service(allow: List<String> = emptyList(), flag: List<String> = emptyList(), cache: IpCacheFile? = cacheFile(),
                        answer: (InetAddress) -> IpIntelligence? = { clean }): LayeredIpLookup {
        val specs = listOf(IpListKind.TOR, IpListKind.VPN).map {
            IpListSpec(it.name.lowercase(), it, URI("https://example.invalid/${it.name}"), Duration.ofHours(1), Duration.ofDays(7), 1)
        }
        val lists = IpLists(directory.resolve("lists"), specs, { uri ->
            (if (uri.path.endsWith("TOR")) "9.9.9.9" else "1.1.1.0/24\n9.9.9.9").toByteArray()
        }, clock, warnings::add).also { it.refreshDue() }
        val api = ProxycheckIpLookup(BoundedTaskExecutor(1, 1, "layered-test"), { calls.incrementAndGet(); answer(it) }, 10, 1, 100,
            Duration.ofHours(1), Duration.ofSeconds(60), clock, cleanTtl = Duration.ofHours(24), restored = cache?.load() ?: emptyMap())
        return LayeredIpLookup(parseRules(allow), parseRules(flag), lists, api, cache, clock, summaries::add)
    }
    private fun parseRules(rules: List<String>) = IpRanges(rules.map { IpRange.parse(it)!! })
    private fun LayeredIpLookup.answer(address: InetAddress) = lookup(address).toCompletableFuture().get(2, TimeUnit.SECONDS)

    @AfterTest fun cleanup() { directory.toFile().deleteRecursively() }

    @Test
    fun `listed addresses are detected without asking the API`() {
        service(answer = { error("must not ask") }).use { service ->
            val tor = service.answer(torExit)!!
            assertEquals(true, tor.tor)
            assertEquals(IpSource.TOR_LIST, tor.source)
            assertTrue(tor.suspicious)
            val vpn = service.answer(vpnExit)!!
            assertEquals(true, vpn.vpn)
            assertNull(vpn.tor)
            assertEquals(IpSource.VPN_LIST, vpn.source)
            assertEquals(0, calls.get())
        }
    }

    @Test
    fun `unlisted address is never clean on its own`() {
        service(answer = { null }).use { assertNull(it.answer(home)) }
        assertEquals(1, calls.get())
    }

    @Test
    fun `allow wins over flag and lists and also covers LAN addresses`() {
        service(allow = listOf("9.9.9.9", "192.168.0.0/16"), flag = listOf("9.9.9.9")).use { service ->
            for (address in listOf(torExit, ip("192.168.1.5"))) {
                val answer = service.answer(address)!!
                assertEquals(listOf<Boolean?>(false, false, false), listOf(answer.vpn, answer.proxy, answer.tor))
                assertEquals(IpSource.ADMIN_RULE, answer.source)
            }
            assertEquals(0, calls.get())
        }
    }

    @Test
    fun `flagged address counts as VPN`() {
        service(flag = listOf("8.8.8.0/24")).use { service ->
            assertEquals(true, service.answer(home)!!.vpn)
            assertEquals(IpSource.ADMIN_RULE, service.answer(home)!!.source)
            assertEquals(0, calls.get())
        }
    }

    @Test
    fun `clean answer lives 24 hours and detection one hour`() {
        val vpn = clean.copy(vpn = true)
        val other = ip("8.8.4.4")
        service(answer = { if (it == home) clean else vpn }).use { service ->
            service.answer(home); service.answer(other)
            clock.now += Duration.ofMinutes(61)
            service.answer(home)
            assertEquals(2, calls.get())
            service.answer(other)
            assertEquals(3, calls.get())
            clock.now += Duration.ofHours(23)
            service.answer(home)
            assertEquals(4, calls.get())
        }
    }

    @Test
    fun `incomplete answer is kept only as long as a detection`() {
        service(answer = { clean.copy(proxy = null) }).use { service ->
            service.answer(home)
            clock.now += Duration.ofMinutes(61)
            service.answer(home)
            assertEquals(2, calls.get())
        }
    }

    @Test
    fun `answers survive a restart and failures do not`() {
        service(answer = { if (it == home) clean else null }).use { it.answer(home); it.answer(ip("8.8.4.4")) }
        assertFalse("8.8.4.4" in file.readText())
        service(answer = { error("must not ask") }).use { assertEquals(clean, it.answer(home)) }
        assertEquals(2, calls.get())
        clock.now += Duration.ofHours(25)
        assertEquals(emptyMap(), cacheFile().load())
    }

    @Test
    fun `cache is saved after five minutes and not rewritten without changes`() {
        service().use { service ->
            service.answer(home)
            service.maintain()
            assertFalse(file.exists())
            clock.now += Duration.ofMinutes(5)
            service.maintain()
            assertTrue("8.8.8.8" in file.readText())
            file.deleteExisting()
            clock.now += Duration.ofMinutes(5)
            service.maintain()
            assertFalse(file.exists())
        }
    }

    @Test
    fun `saved cache is readable only by its owner`() {
        service().use { it.answer(home) }
        if ("posix" !in file.fileSystem.supportedFileAttributeViews()) return
        assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(file.getPosixFilePermissions()))
    }

    @Test
    fun `damaged cache gives one warning and an empty start`() {
        for (content in listOf("{", "[]", """{"version":1,"entries":[{"ip":"example.com"}]}""", """{"version":99,"entries":[]}""")) {
            warnings.clear()
            file.writeText(content)
            assertEquals(emptyMap(), cacheFile().load(), content)
            assertEquals(1, warnings.size, content)
        }
    }

    @Test
    fun `restored entries respect the size limit and the longest lifetime`() {
        val far = clock.now + Duration.ofDays(400)
        cacheFile().save((1..5).associate { "8.8.8.$it" to CachedIp(clean, far) })
        val restored = cacheFile(size = 3).load()
        assertEquals(3, restored.size)
        assertTrue(restored.values.all { it.expires <= clock.now + Duration.ofHours(24) })
    }

    @Test
    fun `unwritable folder does not break lookups or shutdown`() {
        val blocked = directory.resolve("file").also { it.writeText("x") }
        service(cache = IpCacheFile(blocked.resolve("ip-cache.json"), clock, 10, warnings::add)).use { assertEquals(clean, it.answer(home)) }
        assertEquals(1, warnings.size)
    }

    @Test
    fun `daily summary counts every layer without addresses`() {
        service(flag = listOf("8.8.4.4"), answer = { if (it == home) clean else null }).use { service ->
            listOf(home, home, torExit, vpnExit, ip("8.8.4.4"), ip("8.8.8.9")).forEach { service.answer(it) }
            service.maintain()
            assertEquals(emptyList(), summaries)
            clock.now += Duration.ofHours(24)
            service.maintain()
            assertEquals(listOf("IP checks: admin rules 1, Tor list 1, VPN list 1, cache 1, proxycheck.io 1, unanswered 1"), summaries)
        }
        assertEquals(1, summaries.size)
    }

    @Test
    fun `totals are also reported at shutdown`() {
        service().use { it.answer(home) }
        assertEquals(listOf("IP checks: admin rules 0, Tor list 0, VPN list 0, cache 0, proxycheck.io 1, unanswered 0"), summaries)
    }

    @Test
    fun `invalid rules and list addresses are skipped with a warning`() {
        val settings = IpDetectionSettings(allow = listOf("example.com", "8.8.8.8"), torUrl = "http://example.com/tor", vpnIpv6Url = "nonsense")
        assertEquals(1, settings.rules("allow", settings.allow, warnings::add).size)
        assertEquals(listOf("vpn-ipv4"), settings.lists(warnings::add).map { it.id })
        assertEquals(3, warnings.size)
        assertEquals(emptyList(), IpDetectionSettings(torEnabled = false, vpnEnabled = false).lists(warnings::add))
    }
}
