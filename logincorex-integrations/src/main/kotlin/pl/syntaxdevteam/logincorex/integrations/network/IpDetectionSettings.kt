package pl.syntaxdevteam.logincorex.integrations.network

import java.net.URI
import java.time.Duration

/** Local layers used before proxycheck.io. Defaults also apply to configurations written by older versions. */
data class IpDetectionSettings(
    val cleanTtl: Duration = Duration.ofHours(24),
    val diskCache: Boolean = true,
    val allow: List<String> = emptyList(),
    val flag: List<String> = emptyList(),
    val torEnabled: Boolean = true,
    val torUrl: String = "https://check.torproject.org/torbulkexitlist",
    val vpnEnabled: Boolean = true,
    val vpnIpv4Url: String = "https://raw.githubusercontent.com/SyntaxDevTeam/vpn-ip-list/data/vpn-ipv4.txt",
    val vpnIpv6Url: String = "https://raw.githubusercontent.com/SyntaxDevTeam/vpn-ip-list/data/vpn-ipv6.txt",
) {
    init {
        require(cleanTtl.seconds in 1..86_400) { "ip-intelligence.clean-cache-ttl-seconds is out of range" }
    }

    internal fun rules(name: String, entries: List<String>, warn: (String) -> Unit): IpRanges = IpRanges(entries.mapNotNull { entry ->
        IpRange.parse(entry).also { if (it == null) warn("Ignored invalid address in ip-intelligence.exceptions.$name: $entry") }
    })

    internal fun lists(warn: (String) -> Unit): List<IpListSpec> = buildList {
        fun list(id: String, kind: IpListKind, url: String, refresh: Duration, maximumAge: Duration, minimumEntries: Int) {
            val source = try { URI(url) } catch (_: java.net.URISyntaxException) { null }
            if (source?.scheme.equals("https", ignoreCase = true) && source?.host != null) {
                add(IpListSpec(id, kind, source, refresh, maximumAge, minimumEntries))
            } else warn("IP list '$id' is disabled: its URL must start with https://")
        }
        if (torEnabled) list("tor", IpListKind.TOR, torUrl, Duration.ofHours(1), Duration.ofDays(7), 300)
        if (vpnEnabled) {
            list("vpn-ipv4", IpListKind.VPN, vpnIpv4Url, Duration.ofHours(24), Duration.ofDays(30), 1000)
            list("vpn-ipv6", IpListKind.VPN, vpnIpv6Url, Duration.ofHours(24), Duration.ofDays(30), 100)
        }
    }
}
