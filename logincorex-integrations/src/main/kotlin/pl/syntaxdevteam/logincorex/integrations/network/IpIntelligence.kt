package pl.syntaxdevteam.logincorex.integrations.network

import java.net.InetAddress
import java.util.concurrent.CompletionStage

/** Where an answer came from. Labels are shown in staff alerts. */
enum class IpSource(val label: String) {
    PROXYCHECK("proxycheck.io"), TOR_LIST("lista Tor"), VPN_LIST("lista VPN"), ADMIN_RULE("reguła admina")
}

/** Nullable fields mean unavailable, not a negative determination. */
data class IpIntelligence(
    val vpn: Boolean?,
    val proxy: Boolean?,
    val tor: Boolean?,
    val countryCode: String?,
    val asn: String?,
    val continent: String? = null,
    val country: String? = null,
    val region: String? = null,
    val city: String? = null,
    val timezone: String? = null,
    val provider: String? = null,
    val organisation: String? = null,
    val networkType: String? = null,
    val operatorName: String? = null,
    val confidence: Int? = null,
    val riskScore: Int? = null,
    val source: IpSource = IpSource.PROXYCHECK,
) {
    val suspicious: Boolean get() = vpn == true || proxy == true || tor == true
    /** Every signal was checked and none was found. */
    val clean: Boolean get() = vpn == false && proxy == false && tor == false
}

fun interface IpIntelligenceLookup {
    fun lookup(address: InetAddress): CompletionStage<IpIntelligence?>
}
