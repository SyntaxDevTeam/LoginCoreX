package pl.syntaxdevteam.logincorex.integrations.network

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Clock
import java.time.Duration
import java.time.Instant

internal data class CachedIp(val result: IpIntelligence, val expires: Instant)

/** Keeps proxycheck.io answers across restarts. Holds addresses and answers only, for at most 24 hours. */
internal class IpCacheFile(
    private val file: Path,
    private val clock: Clock,
    private val maximumEntries: Int,
    private val warn: (String) -> Unit,
) {
    private val gson = Gson()
    private var saveFailed = false

    fun load(): Map<String, CachedIp> {
        if (!Files.exists(file)) return emptyMap()
        return try {
            val root = JsonParser.parseString(Files.readString(file)).asJsonObject
            require(root["version"].asInt == VERSION)
            val now = clock.instant()
            root.getAsJsonArray("entries").map { it.asJsonObject }.map { entry ->
                val address = entry["ip"].asString
                requireNotNull(IpRange.parse(address))
                val result = requireNotNull(gson.fromJson(entry["result"], IpIntelligence::class.java))
                address to CachedIp(result.copy(source = IpSource.PROXYCHECK),
                    minOf(Instant.ofEpochSecond(entry["expires"].asLong), now.plus(MAXIMUM_TTL)))
            }.filter { (_, cached) -> now < cached.expires }.take(maximumEntries).toMap()
        } catch (failure: Exception) {
            warn("Saved IP cache is unreadable and will be replaced (${failure.javaClass.simpleName})")
            emptyMap()
        }
    }

    fun save(entries: Map<String, CachedIp>) {
        try {
            val array = JsonArray()
            entries.forEach { (address, cached) ->
                array.add(JsonObject().apply {
                    addProperty("ip", address)
                    addProperty("expires", cached.expires.epochSecond)
                    add("result", gson.toJsonTree(cached.result))
                })
            }
            val root = JsonObject().apply { addProperty("version", VERSION); add("entries", array) }
            val folder = file.toAbsolutePath().parent
            Files.createDirectories(folder)
            // Temporary files are created with owner-only permissions where the system supports them.
            val temporary = Files.createTempFile(folder, "ip-cache", ".tmp")
            try {
                Files.writeString(temporary, gson.toJson(root))
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING)
            } finally { Files.deleteIfExists(temporary) }
            saveFailed = false
        } catch (failure: Exception) {
            if (!saveFailed) warn("IP cache could not be saved (${failure.javaClass.simpleName})")
            saveFailed = true
        }
    }

    fun delete() {
        try { Files.deleteIfExists(file) } catch (failure: Exception) {
            warn("Disabled IP cache file could not be deleted (${failure.javaClass.simpleName}); remove ${file.fileName} manually")
        }
    }

    private companion object {
        const val VERSION = 1
        val MAXIMUM_TTL: Duration = Duration.ofHours(24)
    }
}
