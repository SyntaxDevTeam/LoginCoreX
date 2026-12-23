package pl.syntaxdevteam.logincorex.velocity

import kotlin.test.*

class VelocityRiskConfigurationTest {
    @Test fun `upgrade defaults do not enable external requests or an unrelated database`() {
        val config = VelocityRiskConfiguration.parse(emptyMap())
        assertFalse(config.storageEnabled); assertFalse(config.networkEnabled)
        assertEquals(RiskAction.DENY,config.networkAction); assertEquals(RiskAction.ALERT,config.multiAction)
        assertTrue(config.failClosed)
    }
    @Test fun `explicit modes and invalid or overflowing limits are validated`() {
        val config = VelocityRiskConfiguration.parse(mapOf("multi-account" to mapOf("action" to "DENY"),"risk" to mapOf("failure-strategy" to "FAIL_OPEN")))
        assertEquals(RiskAction.DENY,config.multiAction); assertFalse(config.failClosed)
        assertFailsWith<IllegalArgumentException> { VelocityRiskConfiguration.parse(mapOf("risk" to mapOf("maximum-concurrent" to Long.MAX_VALUE))) }
        assertFailsWith<IllegalArgumentException> { VelocityRiskConfiguration.parse(mapOf("ip-intelligence" to mapOf("timeout-millis" to 0))) }
        assertFailsWith<IllegalArgumentException> { VelocityRiskConfiguration.parse(mapOf("risk" to mapOf("failure-strategy" to "ALLOW_ALL"))) }
    }
    @Test fun `local detection settings have defaults and can be changed`() {
        val defaults = VelocityRiskConfiguration.parse(emptyMap()).detection
        assertEquals(pl.syntaxdevteam.logincorex.integrations.network.IpDetectionSettings(), defaults)
        val detection = VelocityRiskConfiguration.parse(mapOf("ip-intelligence" to mapOf(
            "clean-cache-ttl-seconds" to 600, "disk-cache" to false,
            "exceptions" to mapOf("allow" to listOf("203.0.113.7")),
            "lists" to mapOf("tor" to mapOf("enabled" to false), "vpn" to mapOf("ipv4-url" to "https://example.com/v4")),
        ))).detection
        assertEquals(600, detection.cleanTtl.seconds); assertFalse(detection.diskCache)
        assertEquals(listOf("203.0.113.7"), detection.allow); assertFalse(detection.torEnabled)
        assertTrue(detection.vpnEnabled); assertEquals("https://example.com/v4", detection.vpnIpv4Url)
        assertFailsWith<IllegalArgumentException> { VelocityRiskConfiguration.parse(mapOf("ip-intelligence" to mapOf("clean-cache-ttl-seconds" to 86401))) }
        assertFailsWith<IllegalArgumentException> { VelocityRiskConfiguration.parse(mapOf("ip-intelligence" to mapOf("exceptions" to mapOf("allow" to "203.0.113.7")))) }
    }
}
