package pl.syntaxdevteam.logincorex.integrations.network

import java.net.InetAddress
import java.net.URI
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.FileTime
import java.time.Clock
import java.time.Duration
import java.time.Instant

internal enum class IpListKind { TOR, VPN }

internal data class IpListSpec(
    val id: String,
    val kind: IpListKind,
    val source: URI,
    val refresh: Duration,
    val maximumAge: Duration,
    val minimumEntries: Int,
)

internal const val MAXIMUM_LIST_BYTES = 5 * 1024 * 1024
private const val WIDEST_IPV4_PREFIX = 8
private const val WIDEST_IPV6_PREFIX = 19

/** Refuses anything that does not look like a complete list, so a bad download cannot block or admit everyone. */
internal fun parseIpList(content: ByteArray, spec: IpListSpec, previousSize: Int): IpRanges {
    require(content.size <= MAXIMUM_LIST_BYTES) { "file is too large" }
    val lines = String(content, StandardCharsets.UTF_8).lineSequence().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.toList()
    val ranges = lines.mapNotNull(IpRange::parse)
    require((lines.size - ranges.size) * 100L <= lines.size) { "too many damaged lines" }
    require(ranges.size >= spec.minimumEntries) { "only ${ranges.size} entries" }
    require(ranges.none { it.prefix < if (it.first.size == 4) WIDEST_IPV4_PREFIX else WIDEST_IPV6_PREFIX }) { "a range is too wide" }
    require(ranges.size * 2L >= previousSize) { "list shrank from $previousSize to ${ranges.size} entries" }
    return IpRanges(ranges)
}

/** Local copies of public address lists. No entry means "not listed", never "clean". */
internal class IpLists(
    private val directory: Path,
    specs: List<IpListSpec>,
    private val fetch: (URI) -> ByteArray,
    private val clock: Clock,
    private val warn: (String) -> Unit,
) {
    private class Copy(val ranges: IpRanges, val loadedAt: Instant)
    private inner class Entry(val spec: IpListSpec) {
        @Volatile var copy: Copy? = null
        var nextAttempt: Instant = Instant.MIN
        var failing = false
        val file: Path = directory.resolve("${spec.id}.txt")
        fun current(now: Instant): Copy? = copy?.takeIf { now <= it.loadedAt.plus(spec.maximumAge) }
    }
    private val entries = specs.map(::Entry).onEach(::restore)

    fun match(address: InetAddress): Set<IpListKind> {
        val now = clock.instant()
        return entries.filter { entry -> entry.current(now)?.ranges?.contains(address) == true }.mapTo(mutableSetOf()) { it.spec.kind }
    }

    /** Blocking; call from one background thread. */
    fun refreshDue() {
        for (entry in entries) {
            val now = clock.instant()
            if (now < entry.nextAttempt || Thread.currentThread().isInterrupted) continue
            try {
                val content = fetch(entry.spec.source)
                entry.copy = Copy(parseIpList(content, entry.spec, entry.current(now)?.ranges?.size ?: 0), now)
                entry.nextAttempt = now.plus(entry.spec.refresh)
                entry.failing = false
                save(entry, content, now)
            } catch (failure: Exception) {
                if (failure is InterruptedException) { Thread.currentThread().interrupt(); return }
                entry.nextAttempt = now.plus(RETRY)
                if (!entry.failing) warn("IP list '${entry.spec.id}' was not updated (${failure.message ?: failure.javaClass.simpleName}). " +
                    if (entry.current(now) != null) "The previous copy stays in use." else "This list is inactive until a download succeeds.")
                entry.failing = true
            }
        }
    }

    private fun restore(entry: Entry) {
        try {
            if (!Files.isRegularFile(entry.file) || Files.size(entry.file) > MAXIMUM_LIST_BYTES) return
            // A clock change must not make a copy valid forever.
            val savedAt = minOf(Files.getLastModifiedTime(entry.file).toInstant(), clock.instant())
            entry.copy = Copy(parseIpList(Files.readAllBytes(entry.file), entry.spec, 0), savedAt)
            entry.nextAttempt = savedAt.plus(entry.spec.refresh)
        } catch (_: Exception) {
            // A damaged copy is replaced by the first download.
        }
    }

    private fun save(entry: Entry, content: ByteArray, now: Instant) {
        try {
            Files.createDirectories(directory)
            val temporary = Files.createTempFile(directory, entry.spec.id, ".tmp")
            try {
                Files.write(temporary, content)
                Files.setLastModifiedTime(temporary, FileTime.from(now))
                Files.move(temporary, entry.file, StandardCopyOption.REPLACE_EXISTING)
            } finally { Files.deleteIfExists(temporary) }
        } catch (failure: Exception) {
            warn("IP list '${entry.spec.id}' is active but could not be saved (${failure.javaClass.simpleName})")
        }
    }

    private companion object { val RETRY: Duration = Duration.ofMinutes(15) }
}
