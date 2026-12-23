package pl.syntaxdevteam.logincorex.integrations.network

/** The service behind `ip-intelligence.provider`. */
enum class IpProvider(val apiKeyVariable: String) {
    PROXYCHECK("LOGINCOREX_PROXYCHECK_API_KEY"),
    VPNDETECTION("LOGINCOREX_VPNDETECTION_API_KEY");

    companion object {
        fun parse(name: String): IpProvider = requireNotNull(entries.find { it.name.equals(name.trim(), ignoreCase = true) }) {
            "ip-intelligence.provider must be proxycheck or vpndetection"
        }
    }
}
