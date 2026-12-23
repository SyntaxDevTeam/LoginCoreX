package pl.syntaxdevteam.logincorex.integrations.network

import java.net.InetAddress
import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.io.path.*
import kotlin.test.*

class IpListsTest {
    private class TestClock : Clock() {
        var now: Instant = Instant.parse("2026-12-23T12:00:00Z")
        override fun instant() = now
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId): Clock = this
    }
    private val clock = TestClock()
    private val directory: Path = Files.createTempDirectory("ip-lists")
    private val warnings = mutableListOf<String>()
    private val tor = IpListSpec("tor", IpListKind.TOR, URI("https://example.invalid/tor"), Duration.ofHours(1), Duration.ofDays(7), 3)
    private val listed = InetAddress.getByName("198.51.100.1")
    private fun body(count: Int) = (1..count).joinToString("\n") { "198.51.100.$it" }.toByteArray()
    private fun lists(fetch: (URI) -> ByteArray) = IpLists(directory, listOf(tor), fetch, clock, warnings::add)

    @AfterTest fun cleanup() { directory.toFile().deleteRecursively() }

    @Test
    fun `comments and blank lines are skipped`() {
        val text = "# header\n\n198.51.100.1\n198.51.100.2 # note\r\n198.51.100.3\n"
        assertEquals(3, parseIpList(text.toByteArray(), tor, 0).size)
    }

    @Test
    fun `short damaged wide and suddenly halved lists are refused`() {
        fun refused(text: ByteArray, previous: Int = 0) = assertFailsWith<IllegalArgumentException> { parseIpList(text, tor, previous) }
        refused(body(2))
        refused("<html><body>Service unavailable</body></html>".toByteArray())
        refused(body(50) + "\nbroken".toByteArray())
        assertEquals(150, parseIpList(body(150) + "\nbroken".toByteArray(), tor, 0).size)
        refused(body(5) + "\n0.0.0.0/7".toByteArray())
        refused(body(5) + "\n2000::/18".toByteArray())
        refused(body(9), previous = 20)
        assertEquals(10, parseIpList(body(10), tor, 20).size)
    }

    @Test
    fun `download is used saved and repeated only when due`() {
        var calls = 0
        val lists = lists { calls++; body(5) }
        assertEquals(emptySet(), lists.match(listed))
        lists.refreshDue(); lists.refreshDue()
        assertEquals(setOf(IpListKind.TOR), lists.match(listed))
        assertEquals(1, calls)
        clock.now += Duration.ofHours(1)
        lists.refreshDue()
        assertEquals(2, calls)
    }

    @Test
    fun `restart uses the saved copy without a download`() {
        lists { body(5) }.refreshDue()
        val restarted = lists { error("must not download") }
        assertEquals(setOf(IpListKind.TOR), restarted.match(listed))
        restarted.refreshDue()
        assertEquals(emptyList(), warnings)
    }

    @Test
    fun `failed refresh keeps the old copy retries after 15 minutes and warns once per series`() {
        var answer: () -> ByteArray = { body(5) }
        var calls = 0
        val lists = lists { calls++; answer() }
        lists.refreshDue()
        clock.now += Duration.ofHours(1)
        answer = { "<html>error</html>".toByteArray() }
        lists.refreshDue(); lists.refreshDue()
        assertEquals(2, calls)
        clock.now += Duration.ofMinutes(15)
        lists.refreshDue()
        assertEquals(3, calls)
        assertEquals(1, warnings.size)
        assertEquals(setOf(IpListKind.TOR), lists.match(listed))
        clock.now += Duration.ofMinutes(15)
        answer = { body(5) }
        lists.refreshDue()
        clock.now += Duration.ofHours(1)
        answer = { error("offline") }
        lists.refreshDue()
        assertEquals(2, warnings.size)
    }

    @Test
    fun `copy older than its maximum age is ignored and no longer limits the new size`() {
        var size = 20
        var offline = false
        val lists = lists { if (offline) error("offline") else body(size) }
        lists.refreshDue()
        clock.now += Duration.ofDays(7).plusSeconds(1)
        offline = true
        lists.refreshDue()
        assertEquals(emptySet(), lists.match(listed))
        clock.now += Duration.ofMinutes(15)
        offline = false; size = 4
        lists.refreshDue()
        assertEquals(setOf(IpListKind.TOR), lists.match(listed))
    }

    @Test
    fun `saved copy dated in the future still expires`() {
        lists { body(5) }.refreshDue()
        directory.resolve("tor.txt").setLastModifiedTime(FileTime.from(clock.now + Duration.ofDays(365)))
        val restarted = lists { error("offline") }
        clock.now += Duration.ofDays(7).plusSeconds(1)
        assertEquals(emptySet(), restarted.match(listed))
    }

    @Test
    fun `damaged saved copy is replaced and unwritable folder still works in memory`() {
        directory.resolve("tor.txt").writeText("<html>")
        val lists = lists { body(5) }
        lists.refreshDue()
        assertEquals(setOf(IpListKind.TOR), lists.match(listed))
        val blocked = directory.resolve("file").also { it.writeText("x") }
        val memory = IpLists(blocked, listOf(tor), { body(5) }, clock, warnings::add)
        memory.refreshDue()
        assertEquals(setOf(IpListKind.TOR), memory.match(listed))
    }
}
