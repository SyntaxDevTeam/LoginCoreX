package pl.syntaxdevteam.logincorex.velocity.loader

import pl.syntaxdevteam.logincorex.velocity.*
import com.velocitypowered.api.plugin.PluginContainer
import com.velocitypowered.api.proxy.ProxyServer
import org.slf4j.Logger
import pl.syntaxdevteam.logincorex.integrations.mojang.MojangProfileLookup
import pl.syntaxdevteam.logincorex.security.executor.BoundedTaskExecutor
import pl.syntaxdevteam.logincorex.security.flood.ConnectionFloodGate
import pl.syntaxdevteam.logincorex.security.flood.FloodLimit
import pl.syntaxdevteam.core.logging.DebugLevel
import pl.syntaxdevteam.core.proxy.ProxySyntaxCore
import pl.syntaxdevteam.message.SyntaxMessages
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.CompletableFuture
import pl.syntaxdevteam.logincorex.integrations.network.LayeredIpLookup
import pl.syntaxdevteam.logincorex.integrations.network.ProxycheckIpLookup
import pl.syntaxdevteam.logincorex.storage.jdbc.JdbcAccountStorage
import java.util.concurrent.atomic.AtomicBoolean

class PluginInitializer(
    private val plugin: LoginCoreXVelocity,
    private val proxy: ProxyServer,
    private val logger: Logger,
    private val dataDirectory: Path,
) {
    private val ready = AtomicBoolean(false)
    private val stopping = AtomicBoolean(false)
    private val readiness = VelocityReadinessGuard(ready, logger::error)
    private var phase = VelocityReadinessGuard.Phase.CONFIGURATION
    private fun phase(value: VelocityReadinessGuard.Phase) {
        phase = value
        readiness.starting(value)
    }
    private var storageExecutor: BoundedTaskExecutor? = null
    private var storage: JdbcAccountStorage? = null
    private var network: LayeredIpLookup? = null
    private var clientChannel: VelocityClientAuthenticationChannel? = null
    private var staffProof: VelocityStaffProof? = null
    private var admin: VelocityRiskAdmin? = null
    private var executor: BoundedTaskExecutor? = null
    private var loginDiagnostics: VelocityLoginDiagnostics? = null
    private var premiumLookup: MojangProfileLookup? = null
    private var pending: PendingConnectionRegistry? = null
    private var sessions: VelocitySessionRegistry? = null
    private var floodGate: ConnectionFloodGate? = null

    fun onEnable() {
        proxy.eventManager.register(plugin.owner, readiness)
        logger.info("LoginCoreX startup diagnostics LCX-STARTUP; configuration: {}", dataDirectory.resolve("logincorex.yml").toAbsolutePath())
        try {
            val container = container()
            val configuration = VelocityConfiguration.load(dataDirectory, javaClass.classLoader)
            phase(VelocityReadinessGuard.Phase.SYNTAX_CORE)
            ProxySyntaxCore.initVelocity(proxy, container, logger, dataDirectory.toFile(), DebugLevel.OFF, "velocity")
            phase(VelocityReadinessGuard.Phase.MESSAGES)
            val handler = SyntaxMessages.configure(
                VelocityMessageResources(dataDirectory, javaClass.classLoader),
                object : pl.syntaxdevteam.message.PluginMetaProvider { override val name = "LoginCoreX" },
                object : pl.syntaxdevteam.message.MessageLogger {
                    private fun plain(message: String) = net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                        .serialize(net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(message))
                    override fun success(message: String) { logger.info(plain(message)) }
                    override fun err(message: String) { logger.error(plain(message)) }
                },
            )
            plugin.messageHandler = handler
            if (configuration.loginDiagnostics) loginDiagnostics = VelocityLoginDiagnostics(logger::info)
            phase(VelocityReadinessGuard.Phase.EXECUTORS)
            val work = BoundedTaskExecutor(configuration.mojangThreads, configuration.mojangQueue, "logincorex-mojang")
            val connections = PendingConnectionRegistry(Duration.ofSeconds(configuration.pendingTtlSeconds), configuration.maximumPending)
            val flood = ConnectionFloodGate(
                FloodLimit(8, 3, Duration.ofSeconds(1)), FloodLimit(400, 200, Duration.ofSeconds(1)), 50_000,
            )
            executor = work
            pending = connections
            val sessionState = VelocitySessionRegistry(configuration.maximumPending, observe = plugin::observe)
            sessions = sessionState
            plugin.attachSessions(sessionState)
            floodGate = flood
            val lookup = MojangProfileLookup(
                work, Duration.ofMillis(configuration.lookupTimeoutMillis),
                Duration.ofSeconds(configuration.positiveTtlSeconds), Duration.ofSeconds(configuration.negativeTtlSeconds),
                configuration.maximumCacheSize,
                onDiagnostic = { diagnostic ->
                    proxy.scheduler.buildTask(plugin.owner, Runnable {
                        if (!stopping.get()) logger.warn(diagnostic.logLine())
                    }).schedule()
                },
            ).also { premiumLookup = it }
            val risk = configuration.risk
            logger.info("LoginCoreX configured: shared history={}, IP checks={}", risk.storageEnabled, risk.networkEnabled)
            phase(VelocityReadinessGuard.Phase.STAFF_PROOF)
            val proof = VelocityStaffProof(proxy, plugin.owner, risk.proofSecret).also { staffProof = it }
            proxy.eventManager.register(plugin.owner, proof)
            val clientNotifications = VelocityClientAuthenticationChannel(proxy, plugin.owner, ready::get)
                .also { clientChannel = it }
            proxy.eventManager.register(plugin.owner, clientNotifications)
            phase(VelocityReadinessGuard.Phase.IP_LOOKUP)
            val ip = if (risk.networkEnabled && risk.networkAction != RiskAction.DISABLED) LayeredIpLookup.create(
                risk.apiKey, Duration.ofMillis(risk.networkTimeoutMillis), Duration.ofSeconds(risk.cacheTtlSeconds),
                Duration.ofSeconds(risk.failureTtlSeconds), risk.maximumCacheSize, risk.networkConcurrent, risk.requestsPerMinute,
                risk.detection, dataDirectory, logger::info, logger::warn,
                onDenied = {
                    logger.warn(ProxycheckIpLookup.DENIED_WARNING)
                    if (risk.failClosed) logger.warn("risk.failure-strategy is FAIL_CLOSED, so players with unchecked addresses are denied")
                },
            ).also { network = it } else {
                LayeredIpLookup.discardCache(dataDirectory, logger::warn)
                null
            }
            phase(VelocityReadinessGuard.Phase.DATABASE)
            val database = if (risk.storageEnabled) {
                val dbWork = BoundedTaskExecutor(2, 64, "logincorex-proxy-storage").also { storageExecutor = it }
                dbWork.submit {
                    JdbcAccountStorage(risk.jdbcUrl, 2, dbWork, username = risk.databaseUsername, password = risk.databasePassword)
                        .also { storage = it }
                }.thenCompose { db -> db.verifyHistorySchema().thenApply<JdbcAccountStorage?> { db } }
            } else CompletableFuture.completedFuture<JdbcAccountStorage?>(null)
            database.whenComplete { db, failure ->
                synchronized(plugin) {
                if (stopping.get()) { storage?.close(); return@whenComplete }
                if (failure != null) {
                    readiness.failed(phase, StorageStartupDiagnostic.describe(failure))
                    logger.error("LoginCoreX shared history is unavailable; proxy admission remains closed. {}", StorageStartupDiagnostic.describe(failure))
                    proxy.scheduler.buildTask(plugin.owner, Runnable { closeResources() }).schedule()
                    return@whenComplete
                }
                try {
                    phase(VelocityReadinessGuard.Phase.LISTENERS)
                    val commands = VelocityRiskAdmin(proxy, db, proof, ready::get,
                        { key -> handler.stringMessageToComponentNoPrefix("risk", key) }, risk.alertCooldownSeconds, risk.consoleAlerts, risk.showGeo, risk.alertsEnabled, plugin::session)
                    admin = commands
                    proxy.commandManager.register(proxy.commandManager.metaBuilder("logincorex").plugin(plugin.owner).build(), commands)
                    proxy.eventManager.register(plugin.owner, VelocitySessionListener(sessionState))
                    proxy.eventManager.register(plugin.owner, VelocityLoginListener(ready, flood, lookup, connections, sessionState, VelocityLoginMessages(
                        handler.stringMessageToComponentNoPrefix("auth", "unavailable"),
                        handler.stringMessageToComponentNoPrefix("auth", "rate_limited"),
                        handler.stringMessageToComponentNoPrefix("auth", "invalid_username"),
                        handler.stringMessageToComponentNoPrefix("auth", "mojang_unavailable"),
                        handler.stringMessageToComponentNoPrefix("auth", "state_mismatch"),
                        handler.stringMessageToComponentNoPrefix("auth", "vpn_denied"),
                        handler.stringMessageToComponentNoPrefix("auth", "multi_denied"),
                    ), VelocityRiskChecks(db, ip, risk.multiAction, risk.networkAction, risk.failClosed),
                        risk.maximumConcurrent, commands::notify, configuration.admissionTimeoutMillis,
                        { line -> loginDiagnostics?.record(line) }))
                    ready.set(true)
                    logger.info("LoginCoreX Velocity admission is READY; shared history={}, IP checks={}", risk.storageEnabled, risk.networkEnabled)
                } catch (problem: Throwable) {
                    ready.set(false)
                    readiness.failed(phase, problem.javaClass.simpleName)
                    logger.error("LoginCoreX proxy risk initialization failed", problem)
                    proxy.scheduler.buildTask(plugin.owner, Runnable { closeResources() }).schedule()
                }
                }
            }

        } catch (failure: Throwable) {
            ready.set(false)
            readiness.failed(phase, failure.javaClass.simpleName)
            logger.error("LoginCoreX Velocity initialization failed; logins remain closed", failure)
            closeResources()
        }
    }

    fun onDisable() {
        synchronized(plugin) {
            phase(VelocityReadinessGuard.Phase.SHUTDOWN)
            stopping.set(true)
            ready.set(false)
            proxy.commandManager.unregister("logincorex")
        }
        closeResources()
    }

    private fun closeResources() {
        loginDiagnostics?.close()
        plugin.detachSessions()
        clientChannel?.close()
        staffProof?.close()
        admin?.clear()
        network?.close()
        storage?.close()
        storageExecutor?.close()
        pending?.close()
        sessions?.close()
        VelocitySessionIds.clear()
        plugin.detachSessions()
        floodGate?.clear()
        premiumLookup?.close()
        executor?.close()
    }

    private fun container(): PluginContainer = proxy.pluginManager.getPlugin("logincorex")
        .orElseThrow { IllegalStateException("LoginCoreX PluginContainer is unavailable") }

}
