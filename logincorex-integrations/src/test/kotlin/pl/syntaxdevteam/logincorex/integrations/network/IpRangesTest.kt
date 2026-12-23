package pl.syntaxdevteam.logincorex.integrations.network

import java.net.InetAddress
import kotlin.test.*

class IpRangesTest {
    private fun ranges(vararg text: String) = IpRanges(text.map { IpRange.parse(it)!! })
    private fun ip(text: String) = InetAddress.getByName(text)

    @Test
    fun `IPv4 range includes both edges and nothing outside`() {
        val ranges = ranges("198.51.100.64/26", "203.0.113.7")
        for (inside in listOf("198.51.100.64", "198.51.100.127", "203.0.113.7")) assertTrue(ip(inside) in ranges, inside)
        for (outside in listOf("198.51.100.63", "198.51.100.128", "203.0.113.6", "203.0.113.8")) assertFalse(ip(outside) in ranges, outside)
    }

    @Test
    fun `addresses above 127 and prefix zero compare unsigned`() {
        assertTrue(ip("255.255.255.255") in ranges("0.0.0.0/0"))
        assertTrue(ip("200.1.2.3") in ranges("10.0.0.0/8", "200.0.0.0/8"))
        assertFalse(ip("100.1.2.3") in ranges("10.0.0.0/8", "200.0.0.0/8"))
    }

    @Test
    fun `IPv6 ranges are separate from IPv4`() {
        val ranges = ranges("2001:db8:1::/48")
        assertTrue(ip("2001:db8:1:ffff:ffff:ffff:ffff:ffff") in ranges)
        assertFalse(ip("2001:db8:2::") in ranges)
        assertFalse(ip("32.1.13.184") in ranges)
        assertFalse(ip("::1") in ranges("0.0.0.0/0"))
    }

    @Test
    fun `nested and overlapping ranges do not hide the wider one`() {
        val ranges = ranges("10.0.0.0/8", "10.1.0.0/16", "10.1.2.3")
        assertTrue(ip("10.200.0.1") in ranges)
        assertTrue(ip("10.1.2.4") in ranges)
    }

    @Test
    fun `host bits are ignored and spaces trimmed`() {
        assertTrue(ip("198.51.100.1") in ranges(" 198.51.100.77/24 "))
    }

    @Test
    fun `malformed entries and host names are refused`() {
        for (bad in listOf("", "localhost", "example.com", "1.2.3", "1.2.3.4.5", "256.1.1.1", "1.2.3.4/33", "1.2.3.4/-1",
            "1.2.3.4/", "1.2.3.4/a", "1.2.3.4/8/8", "fe80::1%eth0", "2001:db8::/129", "<html>")) assertNull(IpRange.parse(bad), bad)
    }
}
