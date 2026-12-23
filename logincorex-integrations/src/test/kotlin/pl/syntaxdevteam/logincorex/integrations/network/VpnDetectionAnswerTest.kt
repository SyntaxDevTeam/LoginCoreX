package pl.syntaxdevteam.logincorex.integrations.network

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URI
import java.net.http.HttpClient
import java.time.Duration
import kotlin.test.*

class VpnDetectionAnswerTest {
    /** A free key's answer: no proxy flags. */
    private val free = """{"ip":"203.0.113.7","is_bogon":false,"is_vpn":true,"is_relay":false,"is_tor":false,
        "is_anycast":false,"relay":{},"tor":{},"location":{"continent":"EU","continent_name":"Europe","country":"AT",
        "country_name":"Austria","timezone":"Europe/Vienna"},"asn":{"asn":9009,"name":"M247 Europe SRL",
        "domain":"m247global.com","prefix":"203.0.113.0/24","country":"RO","rpki_status":"not_found"},"hostname":""}"""

    @Test
    fun `free answer has VPN and Tor flags and says it does not cover proxies`() {
        val parsed = VpnDetectionAnswer.parse(free)!!
        assertEquals(true, parsed.vpn)
        assertEquals(false, parsed.tor)
        assertNull(parsed.proxy)
        assertFalse(parsed.proxyCovered)
        assertTrue(parsed.suspicious)
        assertEquals("AT", parsed.countryCode)
        assertEquals("Austria", parsed.country)
        assertEquals("Europe", parsed.continent)
        assertEquals("Europe/Vienna", parsed.timezone)
        assertEquals("AS9009", parsed.asn)
        assertEquals("M247 Europe SRL", parsed.provider)
        assertNull(parsed.city)
    }

    @Test
    fun `missing VPN flag stays unknown`() {
        val parsed = VpnDetectionAnswer.parse(free.replace("\"is_vpn\":true,", ""))!!
        assertNull(parsed.vpn)
        assertFalse(parsed.suspicious)
    }

    @Test
    fun `paid answer covers proxies and names the VPN and the company`() {
        fun paid(residential: Boolean) = VpnDetectionAnswer.parse("""{"ip":"203.0.113.7","is_vpn":true,"is_tor":false,
            "is_resproxy":$residential,"is_dcproxy":false,"is_mobproxy":false,"is_ispproxy":false,"is_pubproxy":false,
            "vpn":{"provider":"mullvad","provider_name":"Mullvad"},"location":{"country":"AT","region":"Vienna","city":"Vienna"},
            "asn":{"asn":9009,"name":"M247 Europe SRL","type":"hosting"},"company":{"name":"M247 LTD Vienna Infrastructure"}}""")!!
        assertEquals(true, paid(true).proxy)
        assertEquals(false, paid(false).proxy)
        val parsed = paid(false)
        assertTrue(parsed.proxyCovered)
        assertEquals("Mullvad", parsed.operatorName)
        assertEquals("M247 LTD Vienna Infrastructure", parsed.organisation)
        assertEquals("hosting", parsed.networkType)
        assertEquals("Vienna", parsed.city)
    }

    @Test
    fun `malformed or mistyped values are not trusted`() {
        assertNull(VpnDetectionAnswer.parse("invalid"))
        assertNull(VpnDetectionAnswer.parse("$free{}"))
        val odd = VpnDetectionAnswer.parse("""{"is_vpn":"true","location":{"country":"<click:run_command:'/op x'>"},"asn":{"asn":"9009"}}""")!!
        assertNull(odd.vpn)
        assertNull(odd.countryCode)
        assertNull(odd.asn)
    }

    @Test
    fun `key goes in the Authorization header only when set`() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val seen = mutableListOf<String?>()
        server.createContext("/203.0.113.7") { exchange ->
            seen += exchange.requestHeaders.getFirst("Authorization")
            val bytes = free.toByteArray()
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        HttpClient.newHttpClient().use { client ->
            try {
                for (key in listOf("", "test-key")) {
                    val uri = URI.create("http://127.0.0.1:${server.address.port}/203.0.113.7")
                    val answer = ProxycheckIpLookup.requestHttp(client, "203.0.113.7", uri, Duration.ofSeconds(2), key) { body, _ ->
                        VpnDetectionAnswer.parse(body)
                    }
                    assertEquals(true, answer!!.vpn)
                }
            } finally { server.stop(0) }
        }
        assertEquals(listOf(null, "Bearer test-key"), seen)
    }

    @Test
    fun `provider names are case insensitive and an unknown one is refused`() {
        assertEquals(IpProvider.PROXYCHECK, IpProvider.parse("proxycheck"))
        assertEquals(IpProvider.VPNDETECTION, IpProvider.parse("VPNDetection"))
        assertFailsWith<IllegalArgumentException> { IpProvider.parse("other") }
    }
}
