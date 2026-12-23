package pl.syntaxdevteam.logincorex.integrations.network

import pl.syntaxdevteam.logincorex.security.executor.BoundedTaskExecutor
import java.net.InetAddress
import java.nio.ByteBuffer
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Flow
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

class ProxycheckIpLookupTest {
    private val ip = InetAddress.getByAddress(byteArrayOf(8,8,8,8))
    private val other = InetAddress.getByAddress(byteArrayOf(1,1,1,1))
    private val result = IpIntelligence(true, false, false, "PL", "AS123")
    private class TestClock : Clock() {
        var now = Instant.parse("2026-09-11T12:00:00Z")
        override fun instant() = now
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
    }
    private fun lookup(clock: Clock = TestClock(), size: Int = 2, quota: Int = 10, onDenied: () -> Unit = {}, request: IpRequest) =
        ProxycheckIpLookup(BoundedTaskExecutor(1, 1, "ip-test"), request, size, 1, quota,
            Duration.ofSeconds(60), Duration.ofSeconds(10), clock, onDenied = onDenied)
    private fun address(last: Int) = InetAddress.getByAddress(byteArrayOf(8, 8, 4, last.toByte()))
    private fun ProxycheckIpLookup.answer(address: InetAddress) = lookup(address).toCompletableFuture().get(2, TimeUnit.SECONDS)

    @Test
    fun `parser keeps exact flags and useful bounded v3 network metadata`() {
        val parsed = ProxycheckIpLookup.parse("""{"status":"warning","8.8.8.8":{
            "detections":{"vpn":true,"proxy":false,"tor":null,"hosting":true,"confidence":91,"risk_score":67},
            "location":{"continent":"Europe","country":"Poland","country_code":"PL","region":"Mazowieckie","city":"Warsaw","timezone":"Europe/Warsaw"},
            "network":{"asn":"AS123","provider":"Example ISP","organisation":"Example Network","type":"Residential"},
            "operator":{"name":"Example VPN"}}}""", "8.8.8.8")!!
        assertTrue(parsed.vpn == true)
        assertFalse(parsed.proxy!!)
        assertNull(parsed.tor)
        assertEquals("PL", parsed.countryCode)
        assertEquals("AS123", parsed.asn)
        assertEquals("Europe", parsed.continent)
        assertEquals("Poland", parsed.country)
        assertEquals("Mazowieckie", parsed.region)
        assertEquals("Warsaw", parsed.city)
        assertEquals("Europe/Warsaw", parsed.timezone)
        assertEquals("Example ISP", parsed.provider)
        assertEquals("Example Network", parsed.organisation)
        assertEquals("Residential", parsed.networkType)
        assertEquals("Example VPN", parsed.operatorName)
        assertEquals(91, parsed.confidence)
        assertEquals(67, parsed.riskScore)
        assertFailsWith<IpLookupDeniedException> { ProxycheckIpLookup.parse("""{"status":"denied"}""", "8.8.8.8") }
        assertNull(ProxycheckIpLookup.parse("""{"status":"error"}""", "8.8.8.8"))
        assertNull(ProxycheckIpLookup.parse("invalid", "8.8.8.8"))
        val unknown = ProxycheckIpLookup.parse("""{"status":"ok","8.8.8.8":{
            "detections":{"vpn":"true","hosting":true},"location":{"country_code":"<click:run_command:'/op x'>"}}}""", "8.8.8.8")!!
        assertFalse(unknown.suspicious)
        assertNull(unknown.countryCode)
    }

    @Test
    fun `parser accepts current location aliases and named objects`() {
        val parsed = ProxycheckIpLookup.parse("""{"status":"ok","8.8.8.8":{
            "detections":{},"location":{"continent_name":"Europe","country":"Poland",
            "country_code":"PL","region":"Pomerania","city":{"name":"Gdansk"},"timezone":"Europe/Warsaw"}}}""", "8.8.8.8")!!

        assertEquals("Europe", parsed.continent)
        assertEquals("Gdansk", parsed.city)
        assertEquals("Pomerania", parsed.region)
    }

    @Test
    fun `cache TTL invalidation and capacity limit cause bounded refresh`() {
        val clock = TestClock(); val calls = AtomicInteger()
        lookup(clock, size = 1, request = { calls.incrementAndGet(); result }).use { service ->
            repeat(2) { assertEquals(result, service.lookup(ip).toCompletableFuture().get()) }
            assertEquals(1, calls.get())
            clock.now = clock.now.plusSeconds(61)
            service.lookup(ip).toCompletableFuture().get()
            service.invalidate(ip)
            service.lookup(ip).toCompletableFuture().get()
            service.lookup(other).toCompletableFuture().get()
            service.lookup(ip).toCompletableFuture().get()
            assertEquals(5, calls.get())
        }
    }

    @Test
    fun `same address deduplicates and concurrency rejects other addresses`() {
        val entered = CountDownLatch(1); val release = CountDownLatch(1); val calls = AtomicInteger()
        lookup(request = { calls.incrementAndGet(); entered.countDown(); release.await(5, TimeUnit.SECONDS); result }).use { service ->
            try {
                val first = service.lookup(ip).toCompletableFuture()
                assertTrue(entered.await(2, TimeUnit.SECONDS))
                val second = service.lookup(ip).toCompletableFuture()
                assertNull(service.lookup(other).toCompletableFuture().get())
                release.countDown()
                assertEquals(result, first.get(2, TimeUnit.SECONDS))
                assertEquals(result, second.get(2, TimeUnit.SECONDS))
                assertEquals(1, calls.get())
            } finally { release.countDown() }
        }
    }

    @Test
    fun `minute quota blocks request flood when requests fail`() {
        val clock = TestClock(); val calls = AtomicInteger()
        lookup(clock, quota = 1, request = { calls.incrementAndGet(); error("transport failure") }).use { service ->
            assertNull(service.lookup(ip).toCompletableFuture().get())
            assertNull(service.lookup(other).toCompletableFuture().get())
            clock.now = clock.now.plusSeconds(11)
            assertNull(service.lookup(other).toCompletableFuture().get())
            assertEquals(1, calls.get())
            clock.now = clock.now.plusSeconds(60)
            assertNull(service.lookup(other).toCompletableFuture().get())
            assertEquals(2, calls.get())
        }
    }

    @Test
    fun `single failure is remembered only for its own address`() {
        val calls = AtomicInteger()
        lookup(request = { calls.incrementAndGet(); if (it == ip) error("timeout") else result }).use { service ->
            assertNull(service.answer(ip))
            assertEquals(result, service.answer(other))
            assertNull(service.answer(ip))
            assertEquals(2, calls.get())
        }
    }

    @Test
    fun `three consecutive failures pause every lookup and one probe follows`() {
        val clock = TestClock(); val calls = AtomicInteger()
        lookup(clock, size = 10, request = { calls.incrementAndGet(); null }).use { service ->
            (1..3).forEach { assertNull(service.answer(address(it))) }
            assertNull(service.answer(address(4)))
            assertEquals(3, calls.get())
            clock.now = clock.now.plusSeconds(11)
            assertNull(service.answer(address(5)))
            assertNull(service.answer(address(6)))
            assertEquals(4, calls.get())
        }
    }

    @Test
    fun `success resets the consecutive failure count`() {
        val calls = AtomicInteger()
        lookup(size = 10, request = { calls.incrementAndGet(); if (it == ip) result else null }).use { service ->
            (1..2).forEach { service.answer(address(it)) }
            assertEquals(result, service.answer(ip))
            (3..4).forEach { service.answer(address(it)) }
            service.answer(address(5))
            assertEquals(6, calls.get())
        }
    }

    @Test
    fun `denial pauses at once and is reported once until an answer returns`() {
        val clock = TestClock(); val calls = AtomicInteger(); val reports = AtomicInteger()
        var denied = true
        lookup(clock, size = 10, onDenied = { reports.incrementAndGet() },
            request = { calls.incrementAndGet(); if (denied) throw IpLookupDeniedException() else result }).use { service ->
            assertNull(service.answer(address(1)))
            assertNull(service.answer(address(2)))
            assertEquals(1, calls.get())
            assertEquals(1, reports.get())
            clock.now = clock.now.plusSeconds(11)
            assertNull(service.answer(address(3)))
            assertEquals(1, reports.get())
            clock.now = clock.now.plusSeconds(11)
            denied = false
            assertEquals(result, service.answer(address(4)))
            denied = true
            assertNull(service.answer(address(5)))
            assertEquals(2, reports.get())
        }
    }

    @Test
    fun `failing denial report does not lose the lookup result`() {
        lookup(onDenied = { error("logger failed") }, request = { throw IpLookupDeniedException() }).use { service ->
            assertNull(service.answer(ip))
        }
    }

    @Test
    fun `private addresses and closed service never call transport`() {
        val calls = AtomicInteger()
        val service = lookup(request = { calls.incrementAndGet(); result })
        listOf("127.0.0.1", "10.0.0.1", "192.168.0.1", "100.64.0.1", "::1", "fc00::1", "2001:db8::1").forEach {
            assertNull(service.lookup(InetAddress.getByName(it)).toCompletableFuture().get())
        }
        service.close()
        assertNull(service.lookup(ip).toCompletableFuture().get())
        assertEquals(0, calls.get())
    }

    @Test
    fun `oversized HTTP response cancels before buffering payload`() {
        var cancelled = false
        val subscriber = LimitedBodySubscriber(4)
        subscriber.onSubscribe(object : Flow.Subscription {
            override fun request(n: Long) {}
            override fun cancel() { cancelled = true }
        })
        subscriber.onNext(listOf(ByteBuffer.wrap(byteArrayOf(1,2,3)), ByteBuffer.wrap(byteArrayOf(4,5))))
        assertTrue(cancelled)
        assertTrue(subscriber.body.toCompletableFuture().isCompletedExceptionally)
    }
}
