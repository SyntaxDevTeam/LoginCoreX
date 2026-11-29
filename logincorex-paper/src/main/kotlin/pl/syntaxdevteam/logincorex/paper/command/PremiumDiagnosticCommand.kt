package pl.syntaxdevteam.logincorex.paper.command

import org.bukkit.command.CommandSender
import pl.syntaxdevteam.logincorex.domain.account.AccountUsername
import pl.syntaxdevteam.logincorex.integrations.mojang.MojangProfileLookup
import pl.syntaxdevteam.logincorex.integrations.mojang.MojangProfileLookupResult
import pl.syntaxdevteam.logincorex.integrations.mojang.SessionServerProbe
import pl.syntaxdevteam.logincorex.paper.lifecycle.RuntimeState
import pl.syntaxdevteam.logincorex.paper.premium.PaperPremiumAuthenticationMode
import pl.syntaxdevteam.logincorex.paper.scheduler.PaperPlatformScheduler
import pl.syntaxdevteam.message.MessageHandler
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal class PremiumDiagnosticCommand(
    private val lookup: MojangProfileLookup,
    private val mode: PaperPremiumAuthenticationMode,
    private val runtimeState: () -> RuntimeState,
    private val messages: MessageHandler,
    private val scheduler: PaperPlatformScheduler,
    private val handshakeSummary: () -> String?,
) {
    private val running = AtomicBoolean()
    private var lastStartNanos: Long? = null

    fun execute(sender: CommandSender, rawUsername: String) {
        val username = try {
            AccountUsername.parse(rawUsername)
        } catch (_: IllegalArgumentException) {
            send(sender, "invalid_username")
            return
        }
        if (!running.compareAndSet(false, true)) {
            send(sender, "busy")
            return
        }
        val started = System.nanoTime()
        if (lastStartNanos?.let { started - it < TimeUnit.SECONDS.toNanos(5) } == true) {
            running.set(false)
            send(sender, "busy")
            return
        }
        lastStartNanos = started
        try {
            val profile = lookup.lookupProfile(username).thenApply { result ->
                val status = when (result) {
                    is MojangProfileLookupResult.Premium -> "PREMIUM"
                    MojangProfileLookupResult.NotPremium -> "NOT_PREMIUM"
                    MojangProfileLookupResult.Unavailable, null -> "UNAVAILABLE"
                }
                "$status (${elapsedMillis(started)} ms)"
            }
            val session = lookup.probeSessionServer().thenApply { formatProbe(it, started) }
            val discovery = lookup.probeSessionDiscovery().thenApply { formatProbe(it, started) }
            val services = session.thenCombine(discovery) { verify, discover ->
                "$verify discovery_https=$discover"
            }
            profile.thenCombine(services) { profileResult, sessionResult -> profileResult to sessionResult }
                .whenComplete { result, failure ->
                    running.set(false)
                    scheduler.global {
                        if (failure != null || result == null) {
                            send(sender, "failed")
                        } else {
                            send(sender, "result", mapOf(
                                "mode" to mode.name,
                                "runtime" to runtimeState().name,
                                "profile" to result.first,
                                "session" to result.second,
                            ))
                            lookup.lastLookupDiagnostic()?.let {
                                send(sender, "detail", mapOf("detail" to "last_lookup=${it.logLine()}"))
                            }
                            handshakeSummary()?.let { send(sender, "detail", mapOf("detail" to it)) }
                        }
                    }
                }
        } catch (_: Exception) {
            running.set(false)
            send(sender, "failed")
        }
    }

    private fun elapsedMillis(started: Long) = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)

    private fun formatProbe(probe: SessionServerProbe, started: Long): String {
        val status = probe.httpStatus?.let { "HTTP $it" } ?: probe.failure.toString()
        return "$status (${elapsedMillis(started)} ms)"
    }

    private fun send(sender: CommandSender, key: String, values: Map<String, String> = emptyMap()) {
        sender.sendMessage(messages.stringMessageToComponentNoPrefix("premium_diagnostics", key, values))
    }
}
