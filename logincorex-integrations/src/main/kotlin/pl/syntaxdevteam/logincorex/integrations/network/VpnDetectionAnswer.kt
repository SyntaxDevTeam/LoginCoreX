package pl.syntaxdevteam.logincorex.integrations.network

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.StringReader

/** Reads an answer of `https://api.vpndetection.io/<ip>`. */
internal object VpnDetectionAnswer {
    private val proxyFlags = listOf("is_resproxy", "is_dcproxy", "is_mobproxy", "is_ispproxy", "is_pubproxy")

    fun parse(body: String): IpIntelligence? = runCatching {
        val reader = JsonReader(StringReader(body)).apply { strictness = Strictness.STRICT }
        val root = JsonParser.parseReader(reader).asJsonObject
        if (reader.peek() != JsonToken.END_DOCUMENT) return null
        val location = root.child("location")
        val asn = root.child("asn")
        // Only a paid key's answer has the proxy flags. Without a key, is_vpn can be missing too and stays null.
        val proxies = proxyFlags.mapNotNull { root.flag(it) }
        IpIntelligence(
            vpn = root.flag("is_vpn"),
            proxy = if (proxies.isEmpty()) null else proxies.any { it },
            tor = root.flag("is_tor"),
            countryCode = location?.text("country", 2)?.takeIf(Regex("[A-Z]{2}")::matches),
            asn = asn?.get("asn")?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asLong
                ?.takeIf { it in 1..4_294_967_295 }?.let { "AS$it" },
            continent = location?.text("continent_name", 64),
            country = location?.text("country_name", 64),
            region = location?.text("region", 96),
            city = location?.text("city", 96),
            timezone = location?.text("timezone", 64),
            provider = asn?.text("name", 160),
            organisation = root.child("company")?.text("name", 160),
            networkType = asn?.text("type", 32),
            operatorName = root.child("vpn")?.text("provider_name", 160),
            proxyCovered = proxies.isNotEmpty(),
        )
    }.getOrNull()

    private fun JsonObject.child(key: String): JsonObject? = this[key]?.takeIf { it.isJsonObject }?.asJsonObject

    private fun JsonObject.flag(key: String): Boolean? =
        this[key]?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean

    private fun JsonObject.text(key: String, maximumLength: Int): String? =
        this[key]?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString?.trim()
            ?.takeIf { it.isNotEmpty() && it.length <= maximumLength && it.none(Char::isISOControl) }
}
