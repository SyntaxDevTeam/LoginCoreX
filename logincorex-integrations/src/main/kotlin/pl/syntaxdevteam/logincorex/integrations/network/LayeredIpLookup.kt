package pl.syntaxdevteam.logincorex.integrations.network

import java.io.IOException
import java.net.InetAddress
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.nio.file.Path
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.LongAdder

/** Asks admin rules, local lists and the cache first; proxycheck.io answers only what they do not know. */
class LayeredIpLookup internal constructor(
    private val allow: IpRanges,
    private val flag: IpRanges,
    private val lists: IpLists,
    private val api: ProxycheckIpLookup,
    private val cache: IpCacheFile?,
    private val clock: Clock,
    private val info: (String) -> Unit,
    private val closeBackground: () -> Unit = {},
) : IpIntelligenceLookup, AutoCloseable {
    private enum class Layer(val label: String) {
        ADMIN("admin rules"), TOR("Tor list"), VPN("VPN list"), CACHE("cache"), API("proxycheck.io"), NONE("unanswered")
    }
    private val counters = Layer.entries.associateWith { LongAdder() }
    private var nextSave: Instant = clock.instant().plus(SAVE_INTERVAL)
    private var nextSummary: Instant = clock.instant().plus(SUMMARY_INTERVAL)
    private var savedRevision = api.revision
    private var closed = false

    override fun lookup(address: InetAddress): CompletionStage<IpIntelligence?> {
        if (address in allow) return local(Layer.ADMIN, IpIntelligence(false, false, false, null, null, source = IpSource.ADMIN_RULE))
        if (address in flag) return local(Layer.ADMIN, IpIntelligence(true, null, null, null, null, source = IpSource.ADMIN_RULE))
        val listed = lists.match(address)
        if (listed.isNotEmpty()) {
            val tor = IpListKind.TOR in listed
            return local(if (tor) Layer.TOR else Layer.VPN, IpIntelligence(
                vpn = if (IpListKind.VPN in listed) true else null, proxy = null, tor = if (tor) true else null,
                countryCode = null, asn = null, source = if (tor) IpSource.TOR_LIST else IpSource.VPN_LIST,
            ))
        }
        val cached = api.isCached(address)
        return api.lookup(address).whenComplete { answer, _ ->
            count(if (answer == null) Layer.NONE else if (cached) Layer.CACHE else Layer.API)
        }
    }

    private fun local(layer: Layer, answer: IpIntelligence): CompletionStage<IpIntelligence?> {
        count(layer)
        return CompletableFuture.completedFuture(answer)
    }

    private fun count(layer: Layer) = counters.getValue(layer).increment()

    /** Blocking upkeep, run every minute by one background thread. */
    internal fun maintain() {
        lists.refreshDue()
        synchronized(this) {
            if (closed) return
            val now = clock.instant()
            if (now >= nextSave) { nextSave = now.plus(SAVE_INTERVAL); save() }
            if (now >= nextSummary) { nextSummary = now.plus(SUMMARY_INTERVAL); summarize() }
        }
    }

    private fun save() {
        val revision = api.revision
        if (cache == null || revision == savedRevision) return
        cache.save(api.snapshot())
        savedRevision = revision
    }

    private fun summarize() {
        val totals = counters.mapValues { (_, counter) -> counter.sumThenReset() }
        if (totals.values.any { it > 0 }) info("IP checks: " + totals.entries.joinToString { (layer, total) -> "${layer.label} $total" })
    }

    override fun close() {
        closeBackground()
        synchronized(this) {
            if (closed) return
            closed = true
            save()
            summarize()
        }
        api.close()
    }

    companion object {
        private val SAVE_INTERVAL: Duration = Duration.ofMinutes(5)
        private val SUMMARY_INTERVAL: Duration = Duration.ofHours(24)
        private val DOWNLOAD_TIMEOUT: Duration = Duration.ofSeconds(20)
        private const val CACHE_FILE = "ip-cache.json"

        fun create(apiKey: String, timeout: Duration, ttl: Duration, failureTtl: Duration, maximumSize: Int, maximumConcurrent: Int,
                   requestsPerMinute: Int, settings: IpDetectionSettings, directory: Path,
                   info: (String) -> Unit, warn: (String) -> Unit, onDenied: () -> Unit): LayeredIpLookup {
            val clock = Clock.systemUTC()
            val cache = IpCacheFile(directory.resolve(CACHE_FILE), clock, maximumSize, warn).let { if (settings.diskCache) it else { it.delete(); null } }
            val api = ProxycheckIpLookup.create(apiKey, timeout, ttl, failureTtl, maximumSize, maximumConcurrent, requestsPerMinute,
                onDenied, settings.cleanTtl, cache?.load() ?: emptyMap())
            val client = HttpClient.newBuilder().connectTimeout(DOWNLOAD_TIMEOUT).followRedirects(HttpClient.Redirect.NEVER).build()
            val scheduler = Executors.newSingleThreadScheduledExecutor { task ->
                Thread(task, "logincorex-ip-lists").apply { isDaemon = true }
            }
            val lookup = LayeredIpLookup(settings.rules("allow", settings.allow, warn), settings.rules("flag", settings.flag, warn),
                IpLists(directory.resolve("ip-lists"), settings.lists(warn), { download(client, it) }, clock, warn),
                api, cache, clock, info, closeBackground = { scheduler.shutdownNow(); client.shutdownNow() })
            scheduler.scheduleWithFixedDelay({ val _ = runCatching { lookup.maintain() } }, 0, 1, TimeUnit.MINUTES)
            return lookup
        }

        /** Removes saved addresses when IP checks are turned off. */
        fun discardCache(directory: Path, warn: (String) -> Unit) = IpCacheFile(directory.resolve(CACHE_FILE), Clock.systemUTC(), 1, warn).delete()

        internal fun download(client: HttpClient, source: URI): ByteArray {
            val request = HttpRequest.newBuilder(source).timeout(DOWNLOAD_TIMEOUT).GET().build()
            val response = client.send(request) { LimitedBodySubscriber(MAXIMUM_LIST_BYTES) }
            if (response.statusCode() != 200) throw IOException("HTTP ${response.statusCode()}")
            return response.body()
        }
    }
}
