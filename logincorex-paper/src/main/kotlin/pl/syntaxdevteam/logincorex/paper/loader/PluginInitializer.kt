package pl.syntaxdevteam.logincorex.paper.loader

import pl.syntaxdevteam.logincorex.integrations.api.BoundedAuthEventBus
import pl.syntaxdevteam.logincorex.paper.LoginCoreXPaper
import pl.syntaxdevteam.logincorex.paper.lifecycle.PaperConnectionMaintenanceGate
import pl.syntaxdevteam.logincorex.paper.lifecycle.closeTransport
import pl.syntaxdevteam.logincorex.paper.lifecycle.RetiringResource
import net.minecraft.server.MinecraftServer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean

import io.papermc.paper.configuration.GlobalConfiguration
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.TextReplacementConfig
import pl.syntaxdevteam.logincorex.paper.client.PaperClientAuthenticationChannel
import org.bukkit.plugin.ServicePriority
import pl.syntaxdevteam.logincorex.api.LoginCoreApi
import pl.syntaxdevteam.logincorex.api.AuthEvent
import pl.syntaxdevteam.logincorex.api.AuthEventType
import pl.syntaxdevteam.logincorex.auth.api.*
import pl.syntaxdevteam.logincorex.api.AuthenticationSnapshotProvider
import pl.syntaxdevteam.logincorex.api.AuthenticationStatusProvider
import pl.syntaxdevteam.logincorex.paper.api.PaperAuthenticationStatusProvider
import org.bukkit.command.ConsoleCommandSender
import org.bukkit.entity.Player
import pl.syntaxdevteam.logincorex.domain.account.IdentityType
import pl.syntaxdevteam.logincorex.domain.session.AuthenticationMethod
import org.bukkit.configuration.file.YamlConfiguration
import pl.syntaxdevteam.logincorex.domain.session.ConnectionId
import pl.syntaxdevteam.logincorex.domain.session.ConnectionState
import pl.syntaxdevteam.logincorex.auth.alert.OfflineRiskAlerts
import pl.syntaxdevteam.logincorex.integrations.network.IpDetectionSettings
import pl.syntaxdevteam.logincorex.integrations.network.LayeredIpLookup
import pl.syntaxdevteam.logincorex.integrations.network.ProxycheckIpLookup
import pl.syntaxdevteam.logincorex.paper.alert.PaperStaffProof
import pl.syntaxdevteam.logincorex.security.proof.StaffSessionProof
import pl.syntaxdevteam.logincorex.paper.alert.PaperRiskAlertDelivery
import pl.syntaxdevteam.logincorex.paper.alert.RiskAlertText
import pl.syntaxdevteam.logincorex.auth.login.LockoutPolicy
import pl.syntaxdevteam.logincorex.auth.login.LoginService
import pl.syntaxdevteam.logincorex.auth.premium.VerifiedMojangAuthenticationService
import pl.syntaxdevteam.logincorex.auth.premium.PremiumMigrationCoordinator
import pl.syntaxdevteam.logincorex.auth.premium.PremiumMigrationRecoveryService
import pl.syntaxdevteam.logincorex.auth.premium.PremiumMigrationRunResult
import pl.syntaxdevteam.logincorex.auth.premium.PremiumMigrationService
import pl.syntaxdevteam.logincorex.api.migration.IdentityMigrationProvider
import pl.syntaxdevteam.logincorex.auth.password.PasswordChangeService
import pl.syntaxdevteam.logincorex.auth.login.AccountUnregistrationService
import pl.syntaxdevteam.logincorex.paper.dialog.UnregisterDialogController
import pl.syntaxdevteam.logincorex.paper.dialog.UnregisterDialogText
import pl.syntaxdevteam.logincorex.auth.registration.PasswordPolicy
import pl.syntaxdevteam.logincorex.auth.registration.RegistrationService
import pl.syntaxdevteam.logincorex.auth.session.PreJoinConnectionGate
import pl.syntaxdevteam.logincorex.auth.session.InMemorySessionRegistry
import pl.syntaxdevteam.logincorex.auth.session.LogoutResult
import pl.syntaxdevteam.logincorex.auth.session.LogoutService
import pl.syntaxdevteam.logincorex.auth.ui.AuthenticationFormCoordinator
import pl.syntaxdevteam.logincorex.auth.ui.AuthenticationFormResult
import pl.syntaxdevteam.logincorex.integrations.mojang.MojangProfileLookup
import pl.syntaxdevteam.logincorex.integrations.FailureStrategy
import pl.syntaxdevteam.logincorex.integrations.LoginAdmissionService
import pl.syntaxdevteam.logincorex.paper.integration.PaperIntegrationResolver
import pl.syntaxdevteam.logincorex.paper.dialog.AuthenticationDialogController
import pl.syntaxdevteam.logincorex.paper.dialog.AuthenticationDialogRouter
import pl.syntaxdevteam.logincorex.paper.dialog.ConfigurationAuthenticationDialogController
import pl.syntaxdevteam.logincorex.paper.dialog.ConfigurationAuthenticationRouter
import pl.syntaxdevteam.logincorex.paper.dialog.ConfigurationPremiumMigrationDialogController
import pl.syntaxdevteam.logincorex.paper.dialog.AuthenticationDialogText
import pl.syntaxdevteam.logincorex.paper.dialog.PasswordChangeDialogController
import pl.syntaxdevteam.logincorex.paper.dialog.PasswordChangeDialogText
import pl.syntaxdevteam.logincorex.paper.dialog.PremiumMigrationDialogController
import pl.syntaxdevteam.logincorex.paper.dialog.PremiumMigrationDialogText
import pl.syntaxdevteam.logincorex.paper.command.LogoutCommandGateway
import pl.syntaxdevteam.logincorex.paper.command.MultiAccountCommandController
import pl.syntaxdevteam.logincorex.paper.command.MultiAccountCommandText
import pl.syntaxdevteam.logincorex.paper.command.AccountInfoCommandController
import pl.syntaxdevteam.logincorex.paper.command.AccountInfoCommandText
import pl.syntaxdevteam.logincorex.paper.command.MigrationAdminCommandController
import pl.syntaxdevteam.logincorex.paper.command.MigrationAdminCommandText
import pl.syntaxdevteam.logincorex.paper.command.AdminHelpCommandController
import pl.syntaxdevteam.logincorex.paper.command.AdminHelpCommandText
import pl.syntaxdevteam.logincorex.paper.command.PasswordCommandRegistrar
import pl.syntaxdevteam.logincorex.paper.command.ConsentCommandGateway
import pl.syntaxdevteam.logincorex.paper.privacy.ConsentController
import pl.syntaxdevteam.logincorex.paper.privacy.ConsentGate
import pl.syntaxdevteam.logincorex.paper.privacy.ConsentText
import pl.syntaxdevteam.logincorex.paper.privacy.ConsentPresentation
import pl.syntaxdevteam.logincorex.paper.privacy.ConsentPresentationSelector
import pl.syntaxdevteam.logincorex.paper.command.ReloadCommandGateway
import pl.syntaxdevteam.logincorex.paper.isolation.PreAuthAdmission
import pl.syntaxdevteam.logincorex.paper.isolation.PreJoinConfigurationListener
import pl.syntaxdevteam.logincorex.paper.isolation.PreAuthEntryListener
import pl.syntaxdevteam.logincorex.paper.isolation.PreAuthIsolationListener
import pl.syntaxdevteam.logincorex.paper.isolation.PreAuthIsolationManager
import pl.syntaxdevteam.logincorex.paper.isolation.SessionPreAuthAccess
import pl.syntaxdevteam.logincorex.paper.lifecycle.RuntimeReadiness
import pl.syntaxdevteam.logincorex.paper.lifecycle.RuntimeState
import pl.syntaxdevteam.logincorex.paper.lifecycle.awaitRuntimeCleanup
import pl.syntaxdevteam.logincorex.paper.listener.AuthenticationReadinessListener
import pl.syntaxdevteam.logincorex.paper.migration.ExternalIdentityDataGuardProvider
import pl.syntaxdevteam.logincorex.paper.migration.EssentialsXIdentityMigrationProvider
import pl.syntaxdevteam.logincorex.paper.migration.HorseManagerXIdentityMigrationProvider
import pl.syntaxdevteam.logincorex.paper.migration.LuckPermsIdentityMigrationProvider
import pl.syntaxdevteam.logincorex.paper.migration.PlotsXIdentityMigrationProvider
import pl.syntaxdevteam.logincorex.paper.migration.PremiumMigrationDisconnectCoordinator
import pl.syntaxdevteam.logincorex.paper.migration.PremiumMigrationStartupRecovery
import pl.syntaxdevteam.logincorex.paper.migration.PunisherXIdentityMigrationProvider
import pl.syntaxdevteam.logincorex.paper.migration.FoundationXIdentityMigrationProvider
import pl.syntaxdevteam.logincorex.paper.migration.MigrationRecipeRegistry
import pl.syntaxdevteam.logincorex.paper.migration.MigrationIgnorePolicy
import pl.syntaxdevteam.logincorex.paper.migration.UniversalLocalIdentityMigrationProvider
import pl.syntaxdevteam.logincorex.paper.migration.VanillaPlayerDataMigrationProvider
import pl.syntaxdevteam.logincorex.paper.premium.PaperPremiumAuthenticationMode
import pl.syntaxdevteam.logincorex.paper.premium.PaperPremiumAuthenticationModeSelector
import pl.syntaxdevteam.logincorex.paper.premium.StandalonePremiumProtocolInterceptor
import pl.syntaxdevteam.logincorex.paper.scheduler.PaperPlatformScheduler
import pl.syntaxdevteam.logincorex.paper.security.PaperLoginCheapGuard
import pl.syntaxdevteam.logincorex.security.bot.ConnectionBehaviorGate
import pl.syntaxdevteam.logincorex.security.bot.ConnectionBehaviorPolicy
import pl.syntaxdevteam.logincorex.security.bot.ConnectionBehaviorSignal
import pl.syntaxdevteam.logincorex.security.bot.UsernameBurstGate
import pl.syntaxdevteam.logincorex.security.bot.UsernameBurstPolicy
import pl.syntaxdevteam.logincorex.security.executor.BoundedTaskExecutor
import pl.syntaxdevteam.logincorex.security.flood.ConnectionFloodGate
import pl.syntaxdevteam.logincorex.security.flood.FloodLimit
import pl.syntaxdevteam.logincorex.security.login.LoginAttemptGate
import pl.syntaxdevteam.logincorex.security.password.Argon2Parameters
import pl.syntaxdevteam.logincorex.security.password.Argon2PasswordHasher
import pl.syntaxdevteam.logincorex.security.registration.RegistrationAttemptGate
import pl.syntaxdevteam.logincorex.storage.jdbc.JdbcAccountStorage
import pl.syntaxdevteam.logincorex.storage.jdbc.JdbcDatabaseType
import pl.syntaxdevteam.core.SyntaxCore
import pl.syntaxdevteam.message.MessageHandler
import pl.syntaxdevteam.message.SyntaxMessages
import java.time.Duration
import java.util.UUID

class PluginInitializer(private val plugin: LoginCoreXPaper) {
    private val config get() = plugin.config
    private val server get() = plugin.server
    private val logger get() = plugin.logger
    private val dataFolder get() = plugin.dataFolder
    private val description get() = plugin.pluginMeta
    private val isEnabled get() = plugin.isEnabled
    private val readiness = RuntimeReadiness()
    private val passwordCommandGateway = plugin.passwordCommandGateway
    private val logoutCommandGateway = plugin.logoutCommandGateway
    private val multiAccountCommandGateway = plugin.multiAccountCommandGateway
    private val accountInfoCommandGateway = plugin.accountInfoCommandGateway
    private val migrationAdminCommandGateway = plugin.migrationAdminCommandGateway
    private val adminHelpCommandGateway = plugin.adminHelpCommandGateway
    private val reloadCommandGateway = plugin.reloadCommandGateway
    private val consentCommandGateway = plugin.consentCommandGateway
    private var runtime: RuntimeComponents? = null
    private var maintenance: PaperConnectionMaintenanceGate? = null
    private val active = AtomicBoolean(true)
    private val coreUuidManager = RetiringResource<AutoCloseable>()
    private val bootstrapExecutor = BoundedTaskExecutor(1, 1, "logincorex-bootstrap")
    private val scheduler by lazy { PaperPlatformScheduler(plugin) { active.get() } }

    internal fun isAuthenticated(player: Player): Boolean = readiness.acceptsAuthentication() &&
        runtime?.sessions?.getActive(player.uniqueId) != null && runtime?.consentGate?.isPending(player.uniqueId) != true

    fun onEnable() {
        maintenance = PaperConnectionMaintenanceGate.create(MinecraftServer.getServer())
        maintenance!!.install()
        MinecraftServer.getServer().connection.connections.forEach { closeTransport(it.channel) }
        plugin.saveDefaultConfig()
        if (!plugin.commandsRegistered) {
            val commandPlugin = plugin
            PasswordCommandRegistrar(
                plugin,
                passwordCommandGateway,
                logoutCommandGateway,
                multiAccountCommandGateway,
                accountInfoCommandGateway,
                migrationAdminCommandGateway,
                adminHelpCommandGateway,
                reloadCommandGateway,
                consentCommandGateway,
                authenticationGateway = plugin.authenticationCommandGateway,
                enablePremiumLogin = { player -> commandPlugin.enablePremiumLogin?.invoke(player) },
                unregister = { player -> commandPlugin.unregister?.invoke(player) },
                diagnosePremium = commandPlugin::diagnosePremium,
                canSuggestOnlinePlayers = { sender ->
                    sender is ConsoleCommandSender ||
                        sender is Player &&
                        sender.isOnline &&
                        commandPlugin.isAuthenticated(sender)
                },
            ).register()
            plugin.commandsRegistered = true
        }
        val floodGate = ConnectionFloodGate(
            FloodLimit(8, 3, Duration.ofSeconds(1)), FloodLimit(400, 200, Duration.ofSeconds(1)), 50_000,
        )
        val [usernameBurstGate, behaviorGate] = try {
            val maximumTrackedAddresses = positive("anti-bot.maximum-tracked-addresses")
            UsernameBurstGate(UsernameBurstPolicy(
                positive("anti-bot.username-burst.maximum-distinct-usernames"),
                positive("anti-bot.reconnect-loop.maximum-pre-auth-disconnects"),
                Duration.ofSeconds(positive("anti-bot.username-burst.window-seconds").toLong()),
                Duration.ofSeconds(positive("anti-bot.username-burst.quarantine-seconds").toLong()),
                maximumTrackedAddresses,
            )) to ConnectionBehaviorGate(ConnectionBehaviorPolicy(
                positive("anti-bot.behavior-score.threshold"),
                positive("anti-bot.behavior-score.connection-weight"),
                positive("anti-bot.behavior-score.distinct-username-weight"),
                positive("anti-bot.behavior-score.authentication-failure-weight"),
                positive("anti-bot.behavior-score.pre-auth-disconnect-weight"),
                Duration.ofSeconds(positive("anti-bot.behavior-score.window-seconds").toLong()),
                Duration.ofSeconds(positive("anti-bot.behavior-score.quarantine-seconds").toLong()),
                maximumTrackedAddresses,
            ))
        } catch (failure: Throwable) {
            fail("Anti-bot configuration is invalid", failure)
            server.pluginManager.registerEvents(
                AuthenticationReadinessListener(readiness, PaperLoginCheapGuard(floodGate, null, null)),
                plugin,
            )
            return
        }
        val timeoutGate = try {
            pl.syntaxdevteam.logincorex.security.login.ConnectionTimeoutGate(
                config.getInt("anti-bot.login-timeouts.attempts", 3),
                Duration.ofSeconds(config.getLong("anti-bot.login-timeouts.window-seconds", 0)),
                Duration.ofSeconds(config.getLong("anti-bot.login-timeouts.ban-seconds", 86400)),
                positive("anti-bot.maximum-tracked-addresses"),
            )
        } catch (failure: Throwable) {
            fail("Login timeout configuration is invalid", failure)
            return
        }
        val cheapGuard = PaperLoginCheapGuard(floodGate, usernameBurstGate, behaviorGate, timeoutGate)
        server.pluginManager.registerEvents(AuthenticationReadinessListener(readiness, cheapGuard), plugin)
        if (server.onlineMode) {
            readiness.force(RuntimeState.FAILED)
            logger.severe("Paper standalone requires online-mode=false; authentication remains fail-closed")
            return
        }
        maintenance!!.previousCleanup.whenComplete { _, cleanupFailure ->
            if (!active.get()) return@whenComplete
            if (cleanupFailure != null) {
                scheduler.global { fail("Previous runtime cleanup failed", cleanupFailure) }
                return@whenComplete
            }
            bootstrapExecutor.submit {
                check(active.get()) { "Runtime stopped before library initialization" }
                SyntaxCore.init(plugin, versionType = "paper")
                plugin.loggerX = SyntaxCore.logger
                coreUuidManager.attach(SyntaxCore.uuidManager)
                plugin.versionChecker.checkAndLog()
                check(plugin.versionCompatibility.supports(
                    pl.syntaxdevteam.logincorex.paper.compatibility.VersionCompatibility.CompatibilityFlag.MODERN_LOGIN_EVENTS,
                )) { "Minecraft version lacks required modern login events" }
                SyntaxMessages.initialize(plugin)
                plugin.messageHandler = SyntaxMessages.messages
            }.whenComplete { _, bootstrapFailure ->
                scheduler.global(Runnable {
                    if (bootstrapFailure != null) {
                        fail("LoginCoreX bootstrap failed", bootstrapFailure)
                        return@Runnable
                    }
                    runCatching {
                        startRuntime(plugin.messageHandler, floodGate, usernameBurstGate, behaviorGate, cheapGuard)
                    }.onFailure { fail("LoginCoreX runtime failed", it) }
                })
            }
        }
    }

    internal fun diagnosePremium(sender: org.bukkit.command.CommandSender, username: String) {
        val current = runtime
        val diagnostic = current?.premiumDiagnostic
        if (diagnostic == null) {
            logger.info("[premium-check] runtime=${readiness.current()} profile_probe=UNAVAILABLE")
            return
        }
        diagnostic.execute(sender, username)
    }

    private fun startRuntime(
        messages: MessageHandler,
        floodGate: ConnectionFloodGate,
        usernameBurstGate: UsernameBurstGate,
        behaviorGate: ConnectionBehaviorGate,
        cheapGuard: PaperLoginCheapGuard,
    ) {
        adminHelpCommandGateway.delegate = AdminHelpCommandController(
            AdminHelpCommandText(
                header = messages.stringMessageToComponentNoPrefix("help", "header"),
                playerSection = messages.stringMessageToComponentNoPrefix("help", "player_section"),
                adminSection = messages.stringMessageToComponentNoPrefix("help", "admin_section"),
                changePassword = messages.stringMessageToComponentNoPrefix("help", "change_password"),
                logout = messages.stringMessageToComponentNoPrefix("help", "logout"),
                info = messages.stringMessageToComponentNoPrefix("help", "info"),
                alts = messages.stringMessageToComponentNoPrefix("help", "alts"),
                setPassword = messages.stringMessageToComponentNoPrefix("help", "set_password"),
                migrateStatus = messages.stringMessageToComponentNoPrefix("help", "migrate_status"),
                migrateInspect = messages.stringMessageToComponentNoPrefix("help", "migrate_inspect"),
                migrateRetry = messages.stringMessageToComponentNoPrefix("help", "migrate_retry"),
                migrateRecover = messages.stringMessageToComponentNoPrefix("help", "migrate_recover"),
                reload = messages.stringMessageToComponentNoPrefix("help", "reload"),
                hover = messages.stringMessageToComponentNoPrefix("help", "hover"),
                footer = messages.stringMessageToComponentNoPrefix("help", "footer"),
            ),
            description.version,
        )
        val apiEvents = BoundedAuthEventBus()
        val sessions = InMemorySessionRegistry(apiEvents::observeSession)
        cheapGuard.observeDenial = { username, decision ->
            apiEvents.publish(AuthEvent(
                if (decision == pl.syntaxdevteam.logincorex.paper.security.PaperLoginGuardDecision.DENY_FLOOD)
                    AuthEventType.FLOOD_CONNECTION_DENIED else AuthEventType.BOT_CONNECTION_DENIED,
                java.time.Instant.now(), null, username.take(16), null, null,
            ))
        }
        val storageExecutor = BoundedTaskExecutor(positive("executors.storage-threads"), positive("executors.storage-queue"), "logincorex-storage")
        val passwordExecutor = BoundedTaskExecutor(positive("executors.password-threads"), positive("executors.password-queue"), "logincorex-password")
        val mojangExecutor = BoundedTaskExecutor(positive("executors.mojang-threads"), positive("executors.mojang-queue"), "logincorex-mojang")
        val migrationExecutor = BoundedTaskExecutor(positive("executors.migration-threads"), positive("executors.migration-queue"), "logincorex-migration")
        val migrationIgnorePolicy = MigrationIgnorePolicy(
            config.getStringList("migration.unmanaged-plugin-scan.ignored-plugin-directories"),
        )
        val components = RuntimeComponents(
            sessions, storageExecutor, passwordExecutor, mojangExecutor, migrationExecutor,
            floodGate, usernameBurstGate, behaviorGate,
        )
        components.apiEvents = apiEvents
        runtime = components
        val hasher = Argon2PasswordHasher(Argon2Parameters(
            positive("authentication.password.argon2.iterations"), positive("authentication.password.argon2.memory-kib"),
            positive("authentication.password.argon2.parallelism"),
        ))
        val storageStage = storageExecutor.submit {
            dataFolder.mkdirs()
            val databaseType = JdbcDatabaseType.valueOf(config.getString("storage.type", "SQLITE")!!.uppercase())
            val databaseName = config.getString("storage.remote.database", "logincorex")!!
            val host = config.getString("storage.remote.host", "127.0.0.1")!!
            val configuredPort = positive("storage.remote.port")
            val parameters = config.getString("storage.remote.parameters", "")!!.trim().removePrefix("?")
            val jdbcUrl = when (databaseType) {
                JdbcDatabaseType.SQLITE -> "jdbc:sqlite:${dataFolder.resolve(config.getString("storage.sqlite-file") ?: "logincorex.db").absolutePath}"
                JdbcDatabaseType.MYSQL -> "jdbc:mysql://$host:$configuredPort/$databaseName${parameters.takeIf(String::isNotEmpty)?.let { "?$it" } ?: ""}"
                JdbcDatabaseType.MARIADB -> "jdbc:mariadb://$host:$configuredPort/$databaseName${parameters.takeIf(String::isNotEmpty)?.let { "?$it" } ?: ""}"
                JdbcDatabaseType.POSTGRESQL -> "jdbc:postgresql://$host:$configuredPort/$databaseName${parameters.takeIf(String::isNotEmpty)?.let { "?$it" } ?: ""}"
            }
            JdbcAccountStorage(
                jdbcUrl, positive("storage.pool-size"), storageExecutor, databaseType,
                config.getString("storage.remote.username"),
                System.getenv("LOGINCOREX_DB_PASSWORD") ?: config.getString("storage.remote.password"),
                auditObserver = apiEvents::observeSecurity,
            ).also { components.attachStorage(it) }
        }.thenCompose { storage ->
            storage.migrate().thenCompose {
                storage.loadConnectionTimeouts(positive("anti-bot.maximum-tracked-addresses"))
            }.thenApply { entries ->
                val gate = requireNotNull(cheapGuard.timeoutGate)
                gate.restore(entries.map { (val address, val started, val failures, val bannedUntil) ->
                    pl.syntaxdevteam.logincorex.security.login.ConnectionTimeoutGate.Entry(
                        address, started, failures, bannedUntil,
                    )
                })
                val durable = pl.syntaxdevteam.logincorex.security.login.DurableConnectionTimeouts(gate) { snapshot ->
                    storage.saveConnectionTimeouts(snapshot.map { (val address, val started, val failures, val bannedUntil) ->
                        pl.syntaxdevteam.logincorex.storage.ConnectionTimeoutState(
                            address, started, failures, bannedUntil,
                        )
                    })
                }
                components.attachTimeoutPersistence(durable)
                cheapGuard.durableTimeouts = durable
                storage
            }
        }
        val dummyHashStage = passwordExecutor.submit { hasher.hash("LoginCoreX-dummy-password".toCharArray()) }
        storageStage.thenCombine(dummyHashStage) { storage, dummyHash -> storage to dummyHash }.whenComplete { initialized, failure ->
            scheduler.global(Runnable {
                if (!isEnabled || readiness.current() == RuntimeState.STOPPING) return@Runnable
                if (failure != null) return@Runnable fail("Storage migration or password subsystem failed", failure)
                runCatching {
                    val [storage, dummyHash] = initialized
                    installAuthentication(
                        storage, dummyHash, hasher, messages, scheduler, sessions,
                        passwordExecutor, mojangExecutor, migrationExecutor, migrationIgnorePolicy,
                        usernameBurstGate, behaviorGate, cheapGuard,
                    )
                }.onSuccess {
                    maintenance?.ready()
                    readiness.force(RuntimeState.READY)
                    logger.info("LoginCoreX authentication runtime is READY")
                }.onFailure { fail("Authentication adapters failed to install", it) }
            })
        }
    }

    private fun installAuthentication(
        storage: JdbcAccountStorage,
        dummyHash: String,
        hasher: Argon2PasswordHasher,
        messages: MessageHandler,
        scheduler: PaperPlatformScheduler,
        sessions: InMemorySessionRegistry,
        passwordExecutor: BoundedTaskExecutor,
        mojangExecutor: BoundedTaskExecutor,
        migrationExecutor: BoundedTaskExecutor,
        migrationIgnorePolicy: MigrationIgnorePolicy,
        usernameBurstGate: UsernameBurstGate,
        behaviorGate: ConnectionBehaviorGate,
        cheapGuard: PaperLoginCheapGuard,
    ) {
        val timeoutBan = messages.stringMessageToComponentNoPrefix("auth", "suspicious_connections")
        cheapGuard.timeoutMessage = { remaining ->
            if (remaining == 0) timeoutBan else messages.stringMessageToComponentNoPrefix(
                "auth", "connection_attempts_remaining", mapOf("remaining" to remaining.toString()),
            )
        }
        val consentGate = ConsentGate()
        runtime?.consentGate = consentGate
        val authenticationStatus = PaperAuthenticationStatusProvider(readiness::acceptsAuthentication, { id ->
            if (consentGate.isPending(id)) null else sessions.getActive(id)
        })
        server.servicesManager.register(
            AuthenticationStatusProvider::class.java,
            authenticationStatus,
            plugin,
            ServicePriority.Normal,
        )
        server.servicesManager.register(
            AuthenticationSnapshotProvider::class.java, authenticationStatus, plugin, ServicePriority.Normal,
        )
        val eventBus = requireNotNull(runtime?.apiEvents)
        val api = RuntimeLoginCoreApi(
            readiness::acceptsAuthentication,
            { id -> if (consentGate.isPending(id)) null else sessions.getActive(id) },
            storage::findByMinecraftUuid, storage::findByUsername,
            revoke = { (val connectionId, val sessionNonce) ->
                val result = CompletableFuture<Boolean>().orTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
                scheduler.global {
                    val player = server.getPlayer(connectionId.value)
                    if (player == null) result.complete(false)
                    else scheduler.entity(player) {
                        if (result.isDone) return@entity
                        if (!readiness.acceptsAuthentication() || !player.isOnline ||
                            sessions.get(connectionId)?.sessionNonce != sessionNonce
                        ) {
                            result.complete(false)
                        } else {
                            val revoked = sessions.disconnect(connectionId, sessionNonce) != null
                            if (revoked) player.kick(messages.stringMessageToComponentNoPrefix("auth", "logout_success"))
                            result.complete(revoked)
                        }
                    }
                }
                result
            }, bus = eventBus,
        )
        runtime?.publicApi = api
        server.servicesManager.register(LoginCoreApi::class.java, api, plugin, ServicePriority.Normal)
        val clientChannel = PaperClientAuthenticationChannel(plugin, authenticationStatus)
        runtime?.clientChannel = clientChannel
        clientChannel.register()
        val access = SessionPreAuthAccess(sessions)
        val admission = PreAuthAdmission(positive("authentication.maximum-pre-auth-players"))
        val registrationAttemptGate = RegistrationAttemptGate(
            FloodLimit(
                positive("anti-bot.registration-attempts.capacity"),
                positive("anti-bot.registration-attempts.refill-tokens"),
                Duration.ofSeconds(positive("anti-bot.registration-attempts.refill-seconds").toLong()),
            ),
            positive("anti-bot.maximum-tracked-addresses"),
            Duration.ofSeconds(positive("anti-bot.registration-attempts.state-ttl-seconds").toLong()),
        )
        runtime?.registrationAttemptGate = registrationAttemptGate
        val isolation = PreAuthIsolationManager(plugin, scheduler, access, positive("authentication.timeout-seconds") * 20L,
            messages.stringMessageToComponentNoPrefix("auth", "timeout"))
        val serverMinecraftVersion = org.bukkit.Bukkit.getMinecraftVersion()
        val consentPresentation = ConsentPresentationSelector.select(
            minecraftVersion = serverMinecraftVersion,
            dialogsEnabled = config.getBoolean("privacy.dialogs.enabled", true),
        )
        if (config.getBoolean("privacy.enabled", true)) {
            logger.info("Privacy UI: ${consentPresentation.name} (Minecraft ${serverMinecraftVersion})")
        }
        val consent = ConsentController(
            plugin = plugin,
            scheduler = scheduler,
            sessions = sessions,
            storage = storage,
            isolation = isolation,
            gate = consentGate,
            enabled = config.getBoolean("privacy.enabled", true),
            dialogsEnabled = consentPresentation == ConsentPresentation.MINECRAFT_DIALOG,
            policyVersion = config.getString("privacy.policy-version", "1")!!,
            policyUrl = config.getString("privacy.policy-url", "")!!,
            timeoutTicks = positiveLong("privacy.timeout-seconds") * 20L,
            onAllowed = { id ->
                sessions.getActive(id)?.takeIf { authenticationStatus.isAuthenticated(id) }?.let { session ->
                    eventBus.publish(AuthEvent(AuthEventType.AUTHENTICATION_SUCCESS, java.time.Instant.now(),
                        id, session.username.value, session.sessionNonce, session.snapshot()))
                }
            },
            text = ConsentText(
                title = messages.stringMessageToComponentNoPrefix("privacy", "title"),
                summary = messages.stringMessageToComponentNoPrefix("privacy", "summary"),
                version = messages.stringMessageToComponentNoPrefix("privacy", "version"),
                link = messages.stringMessageToComponentNoPrefix("privacy", "link"),
                accept = messages.stringMessageToComponentNoPrefix("privacy", "accept_button"),
                reject = messages.stringMessageToComponentNoPrefix("privacy", "reject_button"),
                accepted = messages.stringMessageToComponentNoPrefix("privacy", "accepted"),
                rejected = messages.stringMessageToComponentNoPrefix("privacy", "rejected"),
                revoked = messages.stringMessageToComponentNoPrefix("privacy", "revoked"),
                alreadyAccepted = messages.stringMessageToComponentNoPrefix("privacy", "already_accepted"),
                revokeHint = messages.stringMessageToComponentNoPrefix("privacy", "revoke_hint"),
                processing = messages.stringMessageToComponentNoPrefix("privacy", "processing"),
                unavailable = messages.stringMessageToComponentNoPrefix("privacy", "unavailable"),
                pending = messages.stringMessageToComponentNoPrefix("privacy", "pending"),
                usage = messages.stringMessageToComponentNoPrefix("privacy", "usage"),
                timeout = messages.stringMessageToComponentNoPrefix("privacy", "timeout"),
            ),
        )
        consentCommandGateway.delegate = ConsentCommandGateway(consent::command)
        server.pluginManager.registerEvents(consent, plugin)
        val offlineAuthenticationSuccess = messages.stringMessageToComponentNoPrefix("auth", "offline_authentication_success")
        val premiumAuthenticationSuccess = messages.stringMessageToComponentNoPrefix("auth", "premium_authentication_success")
        fun sendAuthenticationSuccess(playerId: UUID, message: Component) {
            scheduler.global {
                server.getPlayer(playerId)?.let { player ->
                    scheduler.entity(player) {
                        if (player.isOnline && !access.isPreAuth(player.uniqueId)) player.sendMessage(message)
                    }
                }
            }
        }
        val proofSecret = System.getenv("LOGINCOREX_STAFF_PROOF_SECRET") ?: config.getString("staff-proof.secret", "")!!
        if (proofSecret.isNotEmpty() && GlobalConfiguration.get().proxies.velocity.enabled) {
            val responder = PaperStaffProof(plugin, StaffSessionProof(proofSecret)) {
                readiness.acceptsAuthentication() && sessions.get(ConnectionId(it.uniqueId))?.state == ConnectionState.ACTIVE
            }
            runtime?.staffProof = responder
            responder.register()
        }
        val networkEnabled = config.getBoolean("ip-intelligence.enabled", false)
        val local = IpDetectionSettings()
        val networkLookup = if (networkEnabled) LayeredIpLookup.create(
            System.getenv("LOGINCOREX_PROXYCHECK_API_KEY") ?: config.getString("ip-intelligence.api-key", "")!!,
            Duration.ofMillis(config.getLong("ip-intelligence.timeout-millis", 2000)),
            Duration.ofSeconds(config.getLong("ip-intelligence.cache-ttl-seconds", 3600)),
            Duration.ofSeconds(config.getLong("ip-intelligence.failure-ttl-seconds", 60)),
            config.getInt("ip-intelligence.maximum-cache-size", 10_000),
            config.getInt("ip-intelligence.maximum-concurrent", 2),
            config.getInt("ip-intelligence.requests-per-minute", 30),
            IpDetectionSettings(
                Duration.ofSeconds(config.getLong("ip-intelligence.clean-cache-ttl-seconds", local.cleanTtl.seconds)),
                config.getBoolean("ip-intelligence.disk-cache", local.diskCache),
                config.getStringList("ip-intelligence.exceptions.allow"),
                config.getStringList("ip-intelligence.exceptions.flag"),
                config.getBoolean("ip-intelligence.lists.tor.enabled", local.torEnabled),
                config.getString("ip-intelligence.lists.tor.url", local.torUrl)!!,
                config.getBoolean("ip-intelligence.lists.vpn.enabled", local.vpnEnabled),
                config.getString("ip-intelligence.lists.vpn.ipv4-url", local.vpnIpv4Url)!!,
                config.getString("ip-intelligence.lists.vpn.ipv6-url", local.vpnIpv6Url)!!,
            ),
            dataFolder.toPath(), logger::info, logger::warning,
            onDenied = { logger.warning(ProxycheckIpLookup.DENIED_WARNING) },
        ) else {
            LayeredIpLookup.discardCache(dataFolder.toPath(), logger::warning)
            null
        }
        runtime?.networkLookup = networkLookup
        val alertDelivery = PaperRiskAlertDelivery(
            recipients = { server.onlinePlayers.toList() },
            entity = scheduler::entity,
            active = { sessions.get(ConnectionId(it.uniqueId))?.state == ConnectionState.ACTIVE },
            current = { readiness.acceptsAuthentication() && sessions.get(it.session.connectionId) === it.session },
            console = if (config.getBoolean("multi-account.alerts.console", true)) ({ message -> server.consoleSender.sendMessage(message) }) else null,
            text = RiskAlertText(
                messages.stringMessageToComponentNoPrefix("risk_alert", "header"),
                messages.stringMessageToComponentNoPrefix("risk_alert", "identity"),
                messages.stringMessageToComponentNoPrefix("risk_alert", "ip"),
                messages.stringMessageToComponentNoPrefix("risk_alert", "accounts"),
                messages.stringMessageToComponentNoPrefix("risk_alert", "network"),
                messages.stringMessageToComponentNoPrefix("risk_alert", "geo"),
                messages.stringMessageToComponentNoPrefix("risk_alert", "network_owner"),
                messages.stringMessageToComponentNoPrefix("risk_alert", "operator"),
                messages.stringMessageToComponentNoPrefix("risk_alert", "hint"),
            ),
            showGeo = networkEnabled && config.getBoolean("ip-intelligence.show-geo", true),
        )
        val riskAlerts = OfflineRiskAlerts(
            storage, networkLookup,
            config.getBoolean("multi-account.alerts.enabled", true),
            config.getBoolean("ip-intelligence.notify-on-vpn", true),
            Duration.ofSeconds(config.getLong("multi-account.alerts.cooldown-seconds", 300)),
            config.getInt("multi-account.alerts.maximum-tracked-accounts", 10_000),
            config.getInt("multi-account.alerts.maximum-concurrent", 2),
            isCurrent = { readiness.acceptsAuthentication() && sessions.get(it.connectionId) === it },
            emit = { alert -> scheduler.global { alertDelivery.deliver(alert) } },
        )
        runtime?.riskAlerts = riskAlerts
        val login = LoginService(storage, hasher, passwordExecutor,
            LoginAttemptGate(FloodLimit(5, 1, Duration.ofSeconds(2)), 50_000), storage, dummyHash,
            LockoutPolicy(positive("authentication.lockout.attempts"), Duration.ofSeconds(positive("authentication.lockout.duration-seconds").toLong())))
        val registration = RegistrationService(storage, hasher, passwordExecutor,
            PasswordPolicy(positive("authentication.password.minimum-length"), positive("authentication.password.maximum-length")),
            attemptGate = registrationAttemptGate, auditSink = storage,
            maximumAccountsPerAddress = positive("anti-bot.registration-attempts.maximum-accounts-per-address"))
        val passwordChange = PasswordChangeService(
            storage, hasher, passwordExecutor,
            PasswordPolicy(positive("authentication.password.minimum-length"), positive("authentication.password.maximum-length")),
            storage,
        )
        val premiumMigration = PremiumMigrationService(login, storage, storage)
        val vanillaMigrationProvider = VanillaPlayerDataMigrationProvider(
            server.worlds.map { it.worldFolder.toPath() },
            dataFolder.toPath().resolve("migration-backups"),
            migrationExecutor,
        )
        val plotsXMigrationProvider = PlotsXIdentityMigrationProvider(server, migrationExecutor)
        val horseManagerXMigrationProvider = HorseManagerXIdentityMigrationProvider(server, migrationExecutor)
        val punisherXMigrationProvider = PunisherXIdentityMigrationProvider(server, migrationExecutor)
        val foundationXMigrationProvider = FoundationXIdentityMigrationProvider(server, migrationExecutor)
        val luckPermsMigrationProvider = server.pluginManager.getPlugin("LuckPerms")
            ?.takeIf { it.isEnabled }
            ?.let {
                LuckPermsIdentityMigrationProvider(
                    server,
                    dataFolder.toPath().resolve("migration-backups").resolve("luckperms"),
                    migrationExecutor,
                )
            }
        val essentialsXMigrationProvider = EssentialsXIdentityMigrationProvider(
            dataFolder.parentFile.toPath().resolve("Essentials").resolve("userdata"),
            dataFolder.toPath().resolve("migration-backups").resolve("essentialsx"),
            migrationExecutor,
        )
        val migrationCoordinator = PremiumMigrationCoordinator(storage, storage, providers = {
            val external = server.servicesManager
                .getRegistrations(IdentityMigrationProvider::class.java)
                .map { it.provider }
            val builtIn = listOfNotNull(
                vanillaMigrationProvider,
                plotsXMigrationProvider,
                horseManagerXMigrationProvider,
                punisherXMigrationProvider,
                foundationXMigrationProvider,
                luckPermsMigrationProvider,
                essentialsXMigrationProvider,
            )
            val managedOwners = (builtIn + external).flatMap { it.managedDataOwners }.toSet()
            val providers = builtIn.toMutableList()
            providers += ExternalIdentityDataGuardProvider(
                enabledPluginNames = {
                    server.pluginManager.plugins.filter { it.isEnabled }.mapTo(mutableSetOf()) { it.name }
                },
                managedDataOwnersSupplier = { managedOwners },
            )
            if (config.getBoolean("migration.unmanaged-plugin-scan.enabled", true)) {
                val configuredExtensions = config
                    .getStringList("migration.unmanaged-plugin-scan.generic-uuid-files.extensions")
                    .map { it.trim().lowercase(java.util.Locale.ROOT).removePrefix(".") }
                    .filter(String::isNotBlank)
                    .toSet()
                providers += UniversalLocalIdentityMigrationProvider(
                    pluginsRoot = dataFolder.parentFile.toPath(),
                    loginCoreDataDirectory = dataFolder.toPath(),
                    backupRoot = dataFolder.toPath().resolve("migration-backups").resolve("universal-local"),
                    managedDataOwnersSupplier = { managedOwners },
                    recipeRegistry = MigrationRecipeRegistry(dataFolder.toPath().resolve("migration-recipes")),
                    executor = migrationExecutor,
                    maximumFiles = positive("migration.unmanaged-plugin-scan.maximum-files"),
                    maximumTotalBytes = positiveLong("migration.unmanaged-plugin-scan.maximum-total-bytes"),
                    genericUuidFilesEnabled = config.getBoolean(
                        "migration.unmanaged-plugin-scan.generic-uuid-files.enabled",
                        true,
                    ),
                    genericExtensions = configuredExtensions.ifEmpty {
                        setOf("yml", "yaml", "json", "toml", "properties")
                    },
                    ignoredPluginDirectoriesSupplier = migrationIgnorePolicy::snapshot,
                )
            }
            providers += external
            providers
        })
        val premiumRecovery = PremiumMigrationRecoveryService(
            storage,
            migrationCoordinator,
            storage,
            dispatchInspection = { task -> scheduler.global(task) },
        )
        val migrationDisconnect = PremiumMigrationDisconnectCoordinator(
            migrationCoordinator,
            scheduler,
            messages.stringMessageToComponentNoPrefix("migration", "prepared"),
            messages.stringMessageToComponentNoPrefix("migration", "identity_conflict"),
        ) { (val username, val sourceMinecraftUuid, val targetMinecraftUuid), result, failure ->
            when {
                failure != null -> logger.log(
                    java.util.logging.Level.SEVERE,
                    "Premium migration pipeline failed for ${username.value}",
                    failure,
                )
                result is PremiumMigrationRunResult.Completed -> logger.info(
                    "Premium migration completed for ${username.value}: " +
                        "$sourceMinecraftUuid -> $targetMinecraftUuid",
                )
                result is PremiumMigrationRunResult.Blocked -> logger.warning(
                    "Premium migration blocked for ${username.value} by ${result.providerId}: ${result.reasonCode}",
                )
                result is PremiumMigrationRunResult.Failed -> logger.warning(
                    "Premium migration failed for ${username.value}" +
                        (result.providerId?.let { " at $it" } ?: "") +
                        ": ${result.reasonCode}",
                )
                result is PremiumMigrationRunResult.AlreadyRunning -> logger.info(
                    "Premium migration is already running for ${username.value}",
                )
            }
        }
        val integrationResolver = PaperIntegrationResolver(server, mojangExecutor)
        val cleanerMode = config.getString("integrations.cleanerx.mode", "AUTO")!!.uppercase()
        val punisherMode = config.getString("integrations.punisherx.mode", "AUTO")!!.uppercase()
        val resolvedCleaner = if (cleanerMode == "DISABLED") null else integrationResolver.usernamePolicy()
        val resolvedPunisher = if (punisherMode == "DISABLED") null else integrationResolver.punishmentProvider()
        val loginAdmission = LoginAdmissionService(
            resolvedCleaner ?: if (cleanerMode == "REQUIRED") pl.syntaxdevteam.logincorex.integrations.UsernamePolicyProvider {
                CompletableFuture.completedFuture(pl.syntaxdevteam.logincorex.integrations.UsernameVerdict.UNAVAILABLE)
            } else null,
            resolvedPunisher ?: if (punisherMode == "REQUIRED") pl.syntaxdevteam.logincorex.integrations.PunishmentProvider {
                CompletableFuture.completedFuture(pl.syntaxdevteam.logincorex.integrations.LoginPunishmentResult.Unavailable())
            } else null,
            FailureStrategy.valueOf(config.getString("integrations.cleanerx.failure-strategy", "FAIL_CLOSED")!!.uppercase()),
            FailureStrategy.valueOf(config.getString("integrations.punisherx.failure-strategy", "FAIL_CLOSED")!!.uppercase()),
        )
        val activationGuard = pl.syntaxdevteam.logincorex.auth.session.AccountActivationGuard { (val id, val username, val minecraftUuid), address ->
            loginAdmission.check(username, minecraftUuid, address).thenApply { decision ->
                if (decision is pl.syntaxdevteam.logincorex.integrations.LoginAdmissionDecision.Deny) {
                    val type = if (decision.reasonCode.startsWith("CLEANER"))
                        pl.syntaxdevteam.logincorex.security.audit.SecurityEventType.USERNAME_POLICY_DENY
                    else pl.syntaxdevteam.logincorex.security.audit.SecurityEventType.PUNISHMENT_DENY
                    val _ = runCatching {
                        storage.record(
                            pl.syntaxdevteam.logincorex.security.audit.SecurityEvent(
                                java.time.Instant.now(),
                                id.value,
                                minecraftUuid,
                                username.value,
                                address,
                                type,
                                decision.reasonCode,
                            )
                        )
                    }
                }
                decision == pl.syntaxdevteam.logincorex.integrations.LoginAdmissionDecision.Allow
            }
        }
        val coordinator = AuthenticationFormCoordinator(login, registration, sessions, activationGuard = activationGuard,
            completionObserver = { (val username, val minecraftUuid, val sessionNonce), result ->
                if (result != AuthenticationFormResult.AUTHENTICATED) eventBus.publish(AuthEvent(
                    AuthEventType.AUTHENTICATION_FAILED, java.time.Instant.now(), minecraftUuid,
                    username.value, sessionNonce, null,
                    if (result == null) pl.syntaxdevteam.logincorex.api.AuthFailureReason.INTERNAL_ERROR
                    else pl.syntaxdevteam.logincorex.api.AuthFailureReason.valueOf(result.name),
                ))
            }, activationListener = { context ->
            admission.release(context.connectionId.value)
            consent.authenticated(context.connectionId.value)
            sendAuthenticationSuccess(context.connectionId.value, offlineAuthenticationSuccess)
            sessions.get(context.connectionId)?.let { session -> val _ = runCatching { riskAlerts.observe(session) } }
        })
        val dialogText = AuthenticationDialogText(
            messages.stringMessageToComponentNoPrefix("auth", "login_title"),
            messages.stringMessageToComponentNoPrefix("auth", "registration_title"),
            messages.stringMessageToComponentNoPrefix("auth", "login_prompt"),
            messages.stringMessageToComponentNoPrefix("auth", "registration_prompt"),
            messages.stringMessageToComponentNoPrefix("auth", "password_label"),
            messages.stringMessageToComponentNoPrefix("auth", "repeat_password_label"),
            messages.stringMessageToComponentNoPrefix("auth", "submit_label"),
            messages.stringMessageToComponentNoPrefix("auth", "disconnect_label"),
            messages.stringMessageToComponentNoPrefix("auth", "password_mismatch"),
            messages.stringMessageToComponentNoPrefix("auth", "invalid_credentials"),
            messages.stringMessageToComponentNoPrefix("auth", "account_locked"),
            messages.stringMessageToComponentNoPrefix("auth", "rate_limited"),
            messages.stringMessageToComponentNoPrefix("auth", "account_exists"),
            messages.stringMessageToComponentNoPrefix("auth", "identity_conflict"),
            messages.stringMessageToComponentNoPrefix("auth", "internal_failure"),
            accessDenied = messages.stringMessageToComponentNoPrefix("auth", "integration_denied"),
            cancelled = messages.stringMessageToComponentNoPrefix("auth", "cancelled"))
        val dialogs = AuthenticationDialogController(coordinator, scheduler, dialogText,
            onOutcome = { context, result ->
                if (result != AuthenticationFormResult.AUTHENTICATED) {
                    behaviorGate.record(context.sourceAddress, ConnectionBehaviorSignal.AUTHENTICATION_FAILURE)
                }
            },
        )
        runtime?.migrationCoordinator = migrationCoordinator
        val premiumMigrationDialogs = PremiumMigrationDialogController(
            premiumMigration,
            scheduler,
            PremiumMigrationDialogText(
                messages.stringMessageToComponentNoPrefix("migration", "title"),
                messages.stringMessageToComponentNoPrefix("migration", "prompt"),
                messages.stringMessageToComponentNoPrefix("migration", "password_label"),
                messages.stringMessageToComponentNoPrefix("auth", "submit_label"),
                messages.stringMessageToComponentNoPrefix("auth", "cancel_label"),
                messages.stringMessageToComponentNoPrefix("auth", "invalid_credentials"),
                messages.stringMessageToComponentNoPrefix("auth", "account_locked"),
                messages.stringMessageToComponentNoPrefix("auth", "rate_limited"),
                messages.stringMessageToComponentNoPrefix("migration", "identity_conflict"),
                messages.stringMessageToComponentNoPrefix("migration", "prepared"),
                messages.stringMessageToComponentNoPrefix("migration", "cancelled"),
                messages.stringMessageToComponentNoPrefix("auth", "internal_failure"),
            ),
        ) { player, ticket ->
            if (player.isOnline) migrationDisconnect.begin(player, ticket)
        }
        val premiumLookup = MojangProfileLookup(
            mojangExecutor,
            Duration.ofMillis(positive("premium.lookup.timeout-millis").toLong()),
            Duration.ofSeconds(positive("premium.lookup.positive-ttl-seconds").toLong()),
            Duration.ofSeconds(positive("premium.lookup.negative-ttl-seconds").toLong()),
            positive("premium.lookup.maximum-cache-size"),
            onDiagnostic = { diagnostic ->
                scheduler.async { plugin.loggerX.info(diagnostic.logLine()) }
            },
        ).also { runtime?.premiumLookup = it }
        val premiumMode = PaperPremiumAuthenticationModeSelector.select(GlobalConfiguration.get().proxies.velocity.enabled)
        when (premiumMode) {
            PaperPremiumAuthenticationMode.STANDALONE_PROTOCOL -> {
                val premiumProtocol = StandalonePremiumProtocolInterceptor(
                    MinecraftServer.getServer(),
                    premiumLookup,
                    cheapGuard,
                    positive("premium.authentication.maximum-concurrent-handshakes"),
                    messages.stringMessageToComponentNoPrefix("auth", "mojang_unavailable"),
                    messages.stringMessageToComponentNoPrefix("auth", "rate_limited"),
                    messages.stringMessageToComponentNoPrefix("auth", "premium_authentication_overloaded"),
                    messages.stringMessageToComponentNoPrefix("auth", "premium_session_invalid"),
                    messages.stringMessageToComponentNoPrefix("auth", "premium_session_unavailable"),
                    config.getBoolean("premium.authentication.diagnostics.enabled", false),
                    config.getInt("premium.authentication.diagnostics.maximum-lines-per-minute", 120).also {
                        require(it > 0) { "premium.authentication.diagnostics.maximum-lines-per-minute must be positive" }
                    },
                    { line -> plugin.loggerX.info(line) },
                ) { logger.log(java.util.logging.Level.WARNING, "Standalone premium login classification failed", it) }
                runtime?.premiumProtocol = premiumProtocol
                premiumProtocol.install()
                logger.info("LoginCoreX premium mode: standalone Paper protocol authentication with bounded HTTPS hasJoined verification")
            }
            PaperPremiumAuthenticationMode.VELOCITY_FORWARDED -> {
                logger.info("LoginCoreX premium mode: Velocity modern forwarding; standalone Paper encryption interceptor disabled")
            }
        }
        runtime?.premiumDiagnostic = pl.syntaxdevteam.logincorex.paper.command.PremiumDiagnosticCommand(
            premiumLookup, premiumMode, readiness::current, messages, scheduler,
            handshakeSummary = { runtime?.premiumProtocol?.diagnosticSummary() },
        )
        val mojangAuthentication = VerifiedMojangAuthenticationService(storage, sessions, storage, activationGuard = activationGuard)
        plugin.authenticationCommandGateway.delegate = pl.syntaxdevteam.logincorex.paper.command.AuthenticationCommandGateway { player, registration ->
            if (readiness.acceptsAuthentication() && player.isOnline && access.isPreAuth(player.uniqueId)) {
                dialogs.reopen(player, registration)
            }
        }
        val premiumRequests = java.util.concurrent.ConcurrentHashMap.newKeySet<UUID>()
        val premiumEnabled = messages.stringMessageToComponentNoPrefix("auth", "premium_login_enabled")
        val premiumSessionRequired = messages.stringMessageToComponentNoPrefix("auth", "premium_login_verified_session_required")
        val premiumReconnect = messages.stringMessageToComponentNoPrefix("migration", "reconnect_verified")
        val premiumEnableFailed = messages.stringMessageToComponentNoPrefix("auth", "internal_failure")
        plugin.enablePremiumLogin = enablePremium@{ player ->
            if (!player.isOnline || !isAuthenticated(player)) return@enablePremium
            val minecraftUuid = player.uniqueId
            val session = sessions.getActive(minecraftUuid)
            val accountId = session?.accountId
            if (session?.identityType == IdentityType.OFFLINE) {
                player.sendMessage(premiumReconnect)
                return@enablePremium
            }
            if (accountId == null || session.identityType != IdentityType.MOJANG || session.minecraftUuid != minecraftUuid ||
                (session.authenticationMethod != AuthenticationMethod.MOJANG && session.authenticationMethod != AuthenticationMethod.PASSWORD)
            ) {
                player.sendMessage(premiumSessionRequired)
                return@enablePremium
            }
            if (!premiumRequests.add(minecraftUuid)) return@enablePremium
            storage.enablePremiumLogin(accountId, minecraftUuid).whenComplete { enabled, failure ->
                premiumRequests.remove(minecraftUuid)
                if (failure != null) logger.log(java.util.logging.Level.WARNING, "Cannot enable premium login", failure)
                scheduler.entity(player) {
                    if (player.isOnline && sessions.getActive(minecraftUuid)?.sessionNonce == session.sessionNonce) {
                        player.sendMessage(if (enabled == true) premiumEnabled else premiumEnableFailed)
                    }
                }
            }
        }
        val unregisterDialogs = UnregisterDialogController(
            AccountUnregistrationService(login, storage, sessions, activationGuard), sessions, scheduler,
            canOpen = { player -> player.isOnline && isAuthenticated(player) },
            text = UnregisterDialogText(
                messages.stringMessageToComponentNoPrefix("unregister", "title"),
                messages.stringMessageToComponentNoPrefix("unregister", "prompt"),
                messages.stringMessageToComponentNoPrefix("password", "current_label"),
                messages.stringMessageToComponentNoPrefix("unregister", "confirm"),
                messages.stringMessageToComponentNoPrefix("auth", "cancel_label"),
                messages.stringMessageToComponentNoPrefix("unregister", "offline_only"),
                messages.stringMessageToComponentNoPrefix("unregister", "denied"),
                messages.stringMessageToComponentNoPrefix("auth", "account_locked"),
                messages.stringMessageToComponentNoPrefix("auth", "rate_limited"),
                messages.stringMessageToComponentNoPrefix("unregister", "success"),
                messages.stringMessageToComponentNoPrefix("auth", "internal_failure"),
            ),
            onFailure = { logger.log(java.util.logging.Level.WARNING, "Account unregistration failed", it) },
        )
        // The in-memory registry has no cross-backend revocation protocol.
        val unregisterUnavailable = messages.stringMessageToComponentNoPrefix("unregister", "storage_unavailable")
        val localAccountStorage = config.getString("storage.type", "SQLITE").equals("SQLITE", ignoreCase = true)
        plugin.unregister = { player ->
            if (localAccountStorage) {
                unregisterDialogs.open(player)
            } else if (isAuthenticated(player)) {
                player.sendMessage(unregisterUnavailable)
            }
        }
        server.pluginManager.registerEvents(unregisterDialogs, plugin)
        val router = AuthenticationDialogRouter(
            storage, dialogs, premiumMigrationDialogs, access, sessions, scheduler,
            premiumLookup = premiumLookup,
            mojangAuthentication = mojangAuthentication,
            loginAdmission = loginAdmission,
            integrationDeniedMessage = messages.stringMessageToComponentNoPrefix("auth", "integration_denied"),
            onAdmissionDenied = { username, address, reason ->
                val type = if (reason.startsWith("CLEANER"))
                    pl.syntaxdevteam.logincorex.security.audit.SecurityEventType.USERNAME_POLICY_DENY
                else pl.syntaxdevteam.logincorex.security.audit.SecurityEventType.PUNISHMENT_DENY
                val _ = runCatching {
                    storage.record(
                        pl.syntaxdevteam.logincorex.security.audit.SecurityEvent(
                            java.time.Instant.now(), null, null, username.value, address, type, reason,
                        )
                    )
                }
            },
            premiumAuthenticationRequiredMessage = messages.stringMessageToComponentNoPrefix("auth", "premium_authentication_required"),
            lookupUnavailableMessage = messages.stringMessageToComponentNoPrefix("auth", "mojang_unavailable"),
            identityConflictMessage = messages.stringMessageToComponentNoPrefix("auth", "identity_conflict"),
            migrationInProgressMessage = messages.stringMessageToComponentNoPrefix("migration", "in_progress"),
            internalFailureMessage = messages.stringMessageToComponentNoPrefix("auth", "internal_failure"),
            onMojangActivated = { player ->
                admission.release(player.uniqueId)
                consent.authenticated(player.uniqueId)
                sendAuthenticationSuccess(player.uniqueId, premiumAuthenticationSuccess)
            },
        ) { logger.log(java.util.logging.Level.WARNING, "Cannot select authentication form", it) }
        server.pluginManager.registerEvents(dialogs, plugin)
        server.pluginManager.registerEvents(premiumMigrationDialogs, plugin)
        server.pluginManager.registerEvents(migrationDisconnect, plugin)
        val passwordDialogs = PasswordChangeDialogController(passwordChange, scheduler, sessions, PasswordChangeDialogText(
            messages.stringMessageToComponentNoPrefix("password", "own_title"),
            messages.stringMessageToComponentNoPrefix("password", "admin_title"),
            messages.stringMessageToComponentNoPrefix("password", "own_prompt"),
            messages.stringMessageToComponentNoPrefix("password", "admin_prompt"),
            messages.stringMessageToComponentNoPrefix("password", "current_label"),
            messages.stringMessageToComponentNoPrefix("password", "new_label"),
            messages.stringMessageToComponentNoPrefix("password", "repeat_label"),
            messages.stringMessageToComponentNoPrefix("auth", "submit_label"),
            messages.stringMessageToComponentNoPrefix("auth", "cancel_label"),
            messages.stringMessageToComponentNoPrefix("auth", "password_mismatch"),
            messages.stringMessageToComponentNoPrefix("password", "invalid_current"),
            messages.stringMessageToComponentNoPrefix("password", "account_not_found"),
            messages.stringMessageToComponentNoPrefix("password", "offline_only"),
            messages.stringMessageToComponentNoPrefix("password", "success"),
            messages.stringMessageToComponentNoPrefix("auth", "internal_failure"),
        )) { username ->
            scheduler.global {
                server.onlinePlayers.firstOrNull { it.name.equals(username.value, ignoreCase = true) }?.let { target ->
                    scheduler.entity(target) {
                        if (target.isOnline) target.kick(messages.stringMessageToComponentNoPrefix("password", "admin_target_kick"))
                    }
                }
            }
        }
        passwordCommandGateway.delegate = passwordDialogs
        migrationAdminCommandGateway.delegate = MigrationAdminCommandController(
            storage = storage,
            coordinator = migrationCoordinator,
            recovery = premiumRecovery,
            dispatch = { sender, task ->
                if (sender is Player) scheduler.entity(sender, task) else scheduler.global(task)
            },
            text = MigrationAdminCommandText(
                title = messages.stringMessageToComponentNoPrefix("migration_admin", "title"),
                close = messages.stringMessageToComponentNoPrefix("migration_admin", "close"),
                notFound = messages.stringMessageToComponentNoPrefix("migration_admin", "not_found"),
                unavailable = messages.stringMessageToComponentNoPrefix("migration_admin", "unavailable"),
                invalidUuid = messages.stringMessageToComponentNoPrefix("migration_admin", "invalid_uuid"),
                onlineBlocked = messages.stringMessageToComponentNoPrefix("migration_admin", "online_blocked"),
                noEvidence = messages.stringMessageToComponentNoPrefix("migration_admin", "no_evidence"),
                notPremium = messages.stringMessageToComponentNoPrefix("migration_admin", "not_premium"),
                identityConflict = messages.stringMessageToComponentNoPrefix("migration_admin", "identity_conflict"),
                status = messages.stringMessageToComponentNoPrefix("migration_admin", "status"),
                summaryReady = messages.stringMessageToComponentNoPrefix("migration_admin", "summary_ready"),
                summaryBlocked = messages.stringMessageToComponentNoPrefix("migration_admin", "summary_blocked"),
                providerReady = messages.stringMessageToComponentNoPrefix("migration_admin", "provider_ready"),
                providerNoData = messages.stringMessageToComponentNoPrefix("migration_admin", "provider_no_data"),
                providerBlocked = messages.stringMessageToComponentNoPrefix("migration_admin", "provider_blocked"),
                reasonFallback = messages.stringMessageToComponentNoPrefix("migration_admin", "reason_fallback"),
                noTicket = messages.stringMessageToComponentNoPrefix("migration_admin", "no_ticket"),
                retryStarted = messages.stringMessageToComponentNoPrefix("migration_admin", "retry_started"),
                completed = messages.stringMessageToComponentNoPrefix("migration_admin", "completed"),
                failed = messages.stringMessageToComponentNoPrefix("migration_admin", "failed"),
                blocked = messages.stringMessageToComponentNoPrefix("migration_admin", "blocked"),
                alreadyRunning = messages.stringMessageToComponentNoPrefix("migration_admin", "already_running"),
                recoveryPrepared = messages.stringMessageToComponentNoPrefix("migration_admin", "recovery_prepared"),
                kindUpgrade = messages.stringMessageToComponentNoPrefix("migration_admin", "kind_upgrade"),
                kindRecovery = messages.stringMessageToComponentNoPrefix("migration_admin", "kind_recovery"),
                kindCandidate = messages.stringMessageToComponentNoPrefix("migration_admin", "kind_candidate"),
                stateInspect = messages.stringMessageToComponentNoPrefix("migration_admin", "state_inspect"),
                statePrepared = messages.stringMessageToComponentNoPrefix("migration_admin", "state_prepared"),
                stateMigrating = messages.stringMessageToComponentNoPrefix("migration_admin", "state_migrating"),
                stateCompleted = messages.stringMessageToComponentNoPrefix("migration_admin", "state_completed"),
                stateFailed = messages.stringMessageToComponentNoPrefix("migration_admin", "state_failed"),
                providerSystem = messages.stringMessageToComponentNoPrefix("migration_admin", "provider_system"),
                providerNames = mapOf(
                    "logincorex:vanilla" to messages.stringMessageToComponentNoPrefix("migration_admin", "provider_vanilla"),
                    "logincorex:plotsx" to messages.stringMessageToComponentNoPrefix("migration_admin", "provider_plotsx"),
                    "logincorex:horsemanagerx" to messages.stringMessageToComponentNoPrefix("migration_admin", "provider_horsemanagerx"),
                    "logincorex:punisherx" to messages.stringMessageToComponentNoPrefix("migration_admin", "provider_punisherx"),
                    "logincorex:foundationx" to messages.stringMessageToComponentNoPrefix("migration_admin", "provider_foundationx"),
                    "logincorex:luckperms" to messages.stringMessageToComponentNoPrefix("migration_admin", "provider_luckperms"),
                    "logincorex:essentialsx" to messages.stringMessageToComponentNoPrefix("migration_admin", "provider_essentialsx"),
                    "logincorex:external-identity-data-guard" to messages.stringMessageToComponentNoPrefix("migration_admin", "provider_external_guard"),
                    "logincorex:unmanaged-plugin-scan" to messages.stringMessageToComponentNoPrefix("migration_admin", "provider_unmanaged_scan"),
                    "logincorex:universal-local" to messages.stringMessageToComponentNoPrefix("migration_admin", "provider_universal_local"),
                ),
                reasonTemplates = mapOf(
                    "NO_VANILLA_UUID_DATA" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_NO_VANILLA_UUID_DATA"),
                    "VANILLA_FILES" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_VANILLA_FILES"),
                    "VANILLA_SYMLINK_REJECTED" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_VANILLA_SYMLINK_REJECTED"),
                    "PLOTSX_COUNTS" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_PLOTSX_COUNTS"),
                    "PLOTSX_MIGRATION_BRIDGE_UNAVAILABLE" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_PLOTSX_MIGRATION_BRIDGE_UNAVAILABLE"),
                    "PLOTSX_NOT_INSTALLED" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_PLOTSX_NOT_INSTALLED"),
                    "HORSEMANAGERX_COUNTS" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_HORSEMANAGERX_COUNTS"),
                    "HORSEMANAGERX_MIGRATION_BRIDGE_UNAVAILABLE" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_HORSEMANAGERX_MIGRATION_BRIDGE_UNAVAILABLE"),
                    "HORSEMANAGERX_NOT_INSTALLED" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_HORSEMANAGERX_NOT_INSTALLED"),
                    "PUNISHERX_COUNTS" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_PUNISHERX_COUNTS"),
                    "PUNISHERX_MIGRATION_BRIDGE_UNAVAILABLE" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_PUNISHERX_MIGRATION_BRIDGE_UNAVAILABLE"),
                    "PUNISHERX_NOT_INSTALLED" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_PUNISHERX_NOT_INSTALLED"),
                    "FOUNDATIONX_COUNTS" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_FOUNDATIONX_COUNTS"),
                    "FOUNDATIONX_MIGRATION_BRIDGE_UNAVAILABLE" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_FOUNDATIONX_MIGRATION_BRIDGE_UNAVAILABLE"),
                    "FOUNDATIONX_NOT_INSTALLED" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_FOUNDATIONX_NOT_INSTALLED"),
                    "FOUNDATIONX_NO_DATA" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_FOUNDATIONX_NO_DATA"),
                    "FOUNDATIONX_TARGET_HAS_DATABASE_DATA" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_FOUNDATIONX_TARGET_HAS_DATABASE_DATA"),
                    "LUCKPERMS_SOURCE_ABSENT" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_LUCKPERMS_SOURCE_ABSENT"),
                    "LUCKPERMS_NOT_INSTALLED" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_LUCKPERMS_NOT_INSTALLED"),
                    "LUCKPERMS_API_UNAVAILABLE" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_LUCKPERMS_API_UNAVAILABLE"),
                    "LUCKPERMS_USER_NODES_READY" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_LUCKPERMS_USER_NODES_READY"),
                    "LUCKPERMS_TARGET_HAS_DIFFERENT_DATA" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_LUCKPERMS_TARGET_HAS_DIFFERENT_DATA"),
                    "ESSENTIALSX_SOURCE_ABSENT" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_ESSENTIALSX_SOURCE_ABSENT"),
                    "ESSENTIALSX_USERDATA_READY" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_ESSENTIALSX_USERDATA_READY"),
                    "ESSENTIALSX_TARGET_WILL_BE_BACKED_UP_AND_REPLACED" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_ESSENTIALSX_TARGET_WILL_BE_BACKED_UP_AND_REPLACED"),
                    "ESSENTIALSX_TARGET_HAS_DIFFERENT_DATA" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_ESSENTIALSX_TARGET_HAS_DIFFERENT_DATA"),
                    "ESSENTIALSX_SYMLINK_REJECTED" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_ESSENTIALSX_SYMLINK_REJECTED"),
                    "ESSENTIALSX_TARGET_NOT_REGULAR_FILE" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_ESSENTIALSX_TARGET_NOT_REGULAR_FILE"),
                    "EXTERNAL_IDENTITY_DATA_CLAIMED_OR_ABSENT" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_EXTERNAL_IDENTITY_DATA_CLAIMED_OR_ABSENT"),
                    "IDENTITY_MIGRATION_PROVIDER_REQUIRED" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_IDENTITY_MIGRATION_PROVIDER_REQUIRED"),
                    "NO_UNMANAGED_LOCAL_UUID_REFERENCES" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_NO_UNMANAGED_LOCAL_UUID_REFERENCES"),
                    "UNMANAGED_PLUGIN_SYMLINK" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNMANAGED_PLUGIN_SYMLINK"),
                    "UNMANAGED_SCAN_FILE_LIMIT" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNMANAGED_SCAN_FILE_LIMIT"),
                    "UNMANAGED_SCAN_BYTE_LIMIT" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNMANAGED_SCAN_BYTE_LIMIT"),
                    "UNMANAGED_UUID_REFERENCES" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNMANAGED_UUID_REFERENCES"),
                    "UNMANAGED_SCAN_LARGE_FILE" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNMANAGED_SCAN_LARGE_FILE"),
                    "PLUGIN_ROOT_UNAVAILABLE" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_PLUGIN_ROOT_UNAVAILABLE"),
                    "NO_UNIVERSAL_LOCAL_UUID_DATA" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_NO_UNIVERSAL_LOCAL_UUID_DATA"),
                    "UNIVERSAL_LOCAL_READY" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNIVERSAL_LOCAL_READY"),
                    "UNIVERSAL_LOCAL_READY_WITH_IGNORED" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNIVERSAL_LOCAL_READY_WITH_IGNORED"),
                    "UNIVERSAL_LOCAL_IGNORED" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNIVERSAL_LOCAL_IGNORED"),
                    "UNIVERSAL_LOCAL_REVIEW_REQUIRED" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNIVERSAL_LOCAL_REVIEW_REQUIRED"),
                    "UNIVERSAL_LOCAL_RECIPE_INVALID" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNIVERSAL_LOCAL_RECIPE_INVALID"),
                    "UNIVERSAL_LOCAL_UNSAFE_PATH" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNIVERSAL_LOCAL_UNSAFE_PATH"),
                    "UNIVERSAL_LOCAL_RECIPE_NOT_UTF8" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNIVERSAL_LOCAL_RECIPE_NOT_UTF8"),
                    "UNIVERSAL_LOCAL_SYMLINK" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNIVERSAL_LOCAL_SYMLINK"),
                    "UNIVERSAL_LOCAL_TARGET_NOT_REGULAR_FILE" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNIVERSAL_LOCAL_TARGET_NOT_REGULAR_FILE"),
                    "UNIVERSAL_LOCAL_TARGET_COLLISION" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNIVERSAL_LOCAL_TARGET_COLLISION"),
                    "UNIVERSAL_LOCAL_SOURCE_CHANGED" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNIVERSAL_LOCAL_SOURCE_CHANGED"),
                    "UNIVERSAL_LOCAL_JOURNAL_MISMATCH" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNIVERSAL_LOCAL_JOURNAL_MISMATCH"),
                    "UNIVERSAL_LOCAL_BACKUP_CONFLICT" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNIVERSAL_LOCAL_BACKUP_CONFLICT"),
                    "UNIVERSAL_LOCAL_ROLLBACK_SYMLINK" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNIVERSAL_LOCAL_ROLLBACK_SYMLINK"),
                    "UNIVERSAL_LOCAL_ROLLBACK_BACKUP_MISSING" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNIVERSAL_LOCAL_ROLLBACK_BACKUP_MISSING"),
                    "UNIVERSAL_LOCAL_UNSAFE_BACKUP_PATH" to messages.stringMessageToComponentNoPrefix("migration_admin", "reason_UNIVERSAL_LOCAL_UNSAFE_BACKUP_PATH"),
                ),
            ),
            isAuthenticated = { player -> sessions.get(ConnectionId(player.uniqueId))?.state == ConnectionState.ACTIVE },
            isReady = { readiness.acceptsAuthentication() },
            isTargetOnline = { uuid -> server.getPlayer(uuid)?.isOnline == true },
        )
        val reloadSuccess = messages.stringMessageToComponentNoPrefix("reload", "success")
        val reloadFailure = messages.stringMessageToComponentNoPrefix("reload", "failure")
        reloadCommandGateway.delegate = ReloadCommandGateway { sender ->
            if (!readiness.acceptsAuthentication()) return@ReloadCommandGateway
            if (sender is Player &&
                (!sender.isOnline || sessions.get(ConnectionId(sender.uniqueId))?.state != ConnectionState.ACTIVE)
            ) {
                return@ReloadCommandGateway
            }
            plugin.reloadRoles()
            migrationExecutor.submit {
                val loaded = YamlConfiguration()
                loaded.load(dataFolder.resolve("config.yml"))
                migrationIgnorePolicy.replace(
                    loaded.getStringList("migration.unmanaged-plugin-scan.ignored-plugin-directories"),
                )
            }.whenComplete { ignored, failure ->
                val task = Runnable {
                    if (sender is Player &&
                        (!sender.isOnline || sessions.get(ConnectionId(sender.uniqueId))?.state != ConnectionState.ACTIVE)
                    ) {
                        return@Runnable
                    }
                    if (failure == null && ignored != null) {
                        sender.sendMessage(
                            reloadSuccess.replaceText(
                                TextReplacementConfig.builder()
                                    .matchLiteral("<count>")
                                    .replacement(Component.text(ignored.size.toString()))
                                    .build(),
                            ),
                        )
                    } else {
                        failure?.let { logger.log(java.util.logging.Level.WARNING, "Cannot reload migration ignore policy", it) }
                        sender.sendMessage(reloadFailure)
                    }
                }
                if (sender is Player) scheduler.entity(sender, task) else scheduler.global(task)
            }
        }
        PremiumMigrationStartupRecovery(
            storage,
            migrationCoordinator,
            scheduler,
            isTargetOnline = { uuid -> server.getPlayer(uuid)?.isOnline == true },
            logger = logger,
            batchLimit = positive("migration.recovery.startup-batch-limit"),
        ).schedule()
        accountInfoCommandGateway.delegate = AccountInfoCommandController(
            inspection = storage,
            alts = storage,
            network = networkLookup,
            mojang = premiumLookup,
            sessions = sessions,
            dispatch = { sender, task ->
                if (sender is Player) scheduler.entity(sender, task) else scheduler.global(task)
            },
            text = AccountInfoCommandText(
                messages.stringMessageToComponentNoPrefix("info", "title"),
                messages.stringMessageToComponentNoPrefix("info", "close"),
                messages.stringMessageToComponentNoPrefix("info", "not_found"),
                messages.stringMessageToComponentNoPrefix("info", "unavailable"),
                messages.stringMessageToComponentNoPrefix("info", "external_identity"),
                messages.stringMessageToComponentNoPrefix("info", "identity"),
                messages.stringMessageToComponentNoPrefix("info", "lifecycle"),
                messages.stringMessageToComponentNoPrefix("info", "session"),
                messages.stringMessageToComponentNoPrefix("info", "ip"),
                messages.stringMessageToComponentNoPrefix("info", "ip_history_header"),
                messages.stringMessageToComponentNoPrefix("info", "ip_history_entry"),
                messages.stringMessageToComponentNoPrefix("info", "geo"),
                messages.stringMessageToComponentNoPrefix("info", "network"),
                messages.stringMessageToComponentNoPrefix("info", "security_header"),
                messages.stringMessageToComponentNoPrefix("info", "security_summary"),
                messages.stringMessageToComponentNoPrefix("info", "security_entry"),
                messages.stringMessageToComponentNoPrefix("info", "alts_header"),
                messages.stringMessageToComponentNoPrefix("info", "alts_entry"),
                messages.stringMessageToComponentNoPrefix("info", "no_data"),
            ),
            isAuthenticated = { player -> sessions.get(ConnectionId(player.uniqueId))?.state == ConnectionState.ACTIVE },
            isReady = { readiness.acceptsAuthentication() },
        )
        multiAccountCommandGateway.delegate = MultiAccountCommandController(
            storage, { sender, task ->
                if (sender is Player) scheduler.entity(sender, task) else scheduler.global(task)
            }, MultiAccountCommandText(
                messages.stringMessageToComponentNoPrefix("alts", "title"),
                messages.stringMessageToComponentNoPrefix("alts", "close"),
                messages.stringMessageToComponentNoPrefix("alts", "header"),
                messages.stringMessageToComponentNoPrefix("alts", "entry"),
                messages.stringMessageToComponentNoPrefix("alts", "empty"),
                messages.stringMessageToComponentNoPrefix("alts", "truncated"),
                messages.stringMessageToComponentNoPrefix("alts", "unavailable"),
                messages.stringMessageToComponentNoPrefix("alts", "not_found"),
            ),
            isAuthenticated = { player -> sessions.get(ConnectionId(player.uniqueId))?.state == ConnectionState.ACTIVE },
            isReady = { readiness.acceptsAuthentication() },
        )
        val logoutService = LogoutService(sessions, storage)
        val logoutKick = messages.stringMessageToComponentNoPrefix("auth", "logout_success")
        val offlineOnly = messages.stringMessageToComponentNoPrefix("password", "offline_only")
        logoutCommandGateway.delegate = LogoutCommandGateway { player ->
            val connectionId = ConnectionId(player.uniqueId)
            when (logoutService.logout(connectionId)) {
                LogoutResult.LOGGED_OUT -> scheduler.entity(player) { if (player.isOnline) player.kick(logoutKick) }
                LogoutResult.NOT_ACTIVE, LogoutResult.NOT_OFFLINE_ACCOUNT -> player.sendMessage(offlineOnly)
            }
        }
        server.pluginManager.registerEvents(passwordDialogs, plugin)
        server.pluginManager.registerEvents(
            PreAuthIsolationListener(access, isolation, sessions, admission, usernameBurstGate, behaviorGate,
                consentGate,
                preJoinOwnsSessionCleanup = config.getBoolean("authentication.prejoin.experimental-enabled", false),
                reopenPremium = { player -> if (readiness.acceptsAuthentication()) premiumMigrationDialogs.reopen(player) },
                unregisterPending = unregisterDialogs::isSubmitting,
            ), plugin,
        )
        if (config.getBoolean("authentication.prejoin.experimental-enabled", false)) {
            val preJoinGate = PreJoinConnectionGate(positive("authentication.prejoin.maximum-pending"))
            val preJoinDialogs = ConfigurationAuthenticationDialogController(
                coordinator, dialogs, sessions, preJoinGate, dialogText,
                onOutcome = { context, result ->
                    if (result != AuthenticationFormResult.AUTHENTICATED) {
                        behaviorGate.record(context.sourceAddress, ConnectionBehaviorSignal.AUTHENTICATION_FAILURE)
                    }
                },
            )
            val preJoinMigrationDialogs = ConfigurationPremiumMigrationDialogController(
                authorization = premiumMigration,
                renderer = premiumMigrationDialogs,
                gate = preJoinGate,
                text = PremiumMigrationDialogText(
                    messages.stringMessageToComponentNoPrefix("migration", "title"),
                    messages.stringMessageToComponentNoPrefix("migration", "prompt"),
                    messages.stringMessageToComponentNoPrefix("migration", "password_label"),
                    messages.stringMessageToComponentNoPrefix("auth", "submit_label"),
                    messages.stringMessageToComponentNoPrefix("auth", "cancel_label"),
                    messages.stringMessageToComponentNoPrefix("auth", "invalid_credentials"),
                    messages.stringMessageToComponentNoPrefix("auth", "account_locked"),
                    messages.stringMessageToComponentNoPrefix("auth", "rate_limited"),
                    messages.stringMessageToComponentNoPrefix("migration", "identity_conflict"),
                    messages.stringMessageToComponentNoPrefix("migration", "prepared"),
                    messages.stringMessageToComponentNoPrefix("migration", "cancelled"),
                    messages.stringMessageToComponentNoPrefix("auth", "internal_failure"),
                ),
                onPrepared = { ticket ->
                    // A short reconnect may overlap the disconnect callback. Keep migration
                    // pending until neither the source nor target UUID has an in-world player
                    // or an LoginCoreX session. Never migrate live player data.
                    fun attemptAfterDisconnect(attemptsLeft: Int) {
                        scheduler.delayedGlobal(20L, Runnable {
                            if (!readiness.acceptsAuthentication()) return@Runnable
                            val occupied = listOf(ticket.sourceMinecraftUuid, ticket.targetMinecraftUuid).any { id ->
                                server.getPlayer(id)?.isOnline == true ||
                                    sessions.get(ConnectionId(id)) != null
                            }
                            if (occupied) {
                                if (attemptsLeft > 0) attemptAfterDisconnect(attemptsLeft - 1)
                                else logger.warning("Pre-join migration deferred after reconnect collisions; restart recovery can resume ticket")
                                return@Runnable
                            }
                            migrationCoordinator.migrate(ticket).whenComplete { result, failure ->
                                if (failure != null) logger.log(java.util.logging.Level.WARNING,
                                    "Pre-join premium migration failed", failure)
                                else logger.info("Pre-join migration result: " + result?.javaClass?.simpleName)
                            }
                        })
                    }
                    attemptAfterDisconnect(30)
                },
            )
            val preJoinRouter = ConfigurationAuthenticationRouter(
                storage = storage,
                dialogs = preJoinDialogs,
                migrationDialogs = preJoinMigrationDialogs,
                sessions = sessions,
                gate = preJoinGate,
                lookup = premiumLookup,
                mojang = mojangAuthentication,
                admission = loginAdmission,
                integrationDeniedMessage = messages.stringMessageToComponentNoPrefix("auth", "integration_denied"),
                premiumRequiredMessage = messages.stringMessageToComponentNoPrefix("auth", "premium_authentication_required"),
                lookupUnavailableMessage = messages.stringMessageToComponentNoPrefix("auth", "mojang_unavailable"),
                identityConflictMessage = messages.stringMessageToComponentNoPrefix("auth", "identity_conflict"),
                migrationRequiredMessage = messages.stringMessageToComponentNoPrefix("migration", "in_progress"),
                migrationInProgressMessage = messages.stringMessageToComponentNoPrefix("migration", "in_progress"),
                internalFailureMessage = messages.stringMessageToComponentNoPrefix("auth", "internal_failure"),
                onMojangActivated = { id ->
                    admission.release(id)
                },
                onAdmissionDenied = { (val username, val sourceAddress), reason ->
                    val type = if (reason.startsWith("CLEANER"))
                        pl.syntaxdevteam.logincorex.security.audit.SecurityEventType.USERNAME_POLICY_DENY
                    else pl.syntaxdevteam.logincorex.security.audit.SecurityEventType.PUNISHMENT_DENY
                    val _ = runCatching {
                        storage.record(
                            pl.syntaxdevteam.logincorex.security.audit.SecurityEvent(
                                java.time.Instant.now(), null, null, username.value, sourceAddress,
                                type, reason,
                            )
                        )
                    }
                },
                onFailure = { logger.log(java.util.logging.Level.WARNING, "Pre-join authentication routing failed", it) },
            )
            val preJoinListener = PreJoinConfigurationListener(
                sessions = sessions,
                gate = preJoinGate,
                dialogs = preJoinDialogs,
                migrationDialogs = preJoinMigrationDialogs,
                router = preJoinRouter,
                isReady = readiness::acceptsAuthentication,
                timeout = Duration.ofSeconds(positiveLong("authentication.timeout-seconds")),
                unavailableMessage = messages.stringMessageToComponentNoPrefix("auth", "startup_failed"),
                capacityMessage = messages.stringMessageToComponentNoPrefix("auth", "pre_auth_full"),
                timeoutMessage = messages.stringMessageToComponentNoPrefix("auth", "timeout"),
                onPreAuth = consent::prepareConnection,
                onPreAuthEnd = consent::discardConnection,
                onWorldJoin = { id ->
                    consent.authenticated(id)
                    val method = sessions.get(ConnectionId(id))?.authenticationMethod
                    sendAuthenticationSuccess(id, if (method ==
                        AuthenticationMethod.MOJANG
                    ) premiumAuthenticationSuccess else offlineAuthenticationSuccess)
                },
            )
            runtime?.preJoinListener = preJoinListener
            server.pluginManager.registerEvents(preJoinDialogs, plugin)
            server.pluginManager.registerEvents(preJoinMigrationDialogs, plugin)
            server.pluginManager.registerEvents(preJoinListener, plugin)
            logger.warning("EXPERIMENTAL pre-join configuration authentication enabled; real-client, premium migration and 26.x compatibility tests remain open")
        } else {
            server.pluginManager.registerEvents(PreAuthEntryListener(
                sessions, isolation, admission,
                messages.stringMessageToComponentNoPrefix("auth", "pre_auth_full"),
                onEntered = { player -> consent.prepare(player.uniqueId); router.route(player) },
            ), plugin)
        }
    }

    private fun positive(path: String): Int = config.getInt(path).also { require(it > 0) { "$path must be positive" } }
    private fun positiveLong(path: String): Long = config.getLong(path).also { require(it > 0L) { "$path must be positive" } }
    private fun fail(message: String, failure: Throwable) {
        readiness.force(RuntimeState.FAILED)
        maintenance?.stop(CompletableFuture.completedFuture(null),
            MinecraftServer.getServer().connection.connections.map { it.channel })
        logger.log(java.util.logging.Level.SEVERE, "$message; authentication remains closed", failure)
    }

    fun onDisable() {
        active.set(false)
        coreUuidManager.stopAccepting()
        readiness.force(RuntimeState.STOPPING)
        val cleanup = CompletableFuture<Void>()
        maintenance?.stop(cleanup, MinecraftServer.getServer().connection.connections.map { it.channel })
        server.servicesManager.unregisterAll(plugin)
        plugin.enablePremiumLogin = null
        plugin.unregister = null
        plugin.authenticationCommandGateway.delegate = null
        passwordCommandGateway.delegate = null
        logoutCommandGateway.delegate = null
        multiAccountCommandGateway.delegate = null
        accountInfoCommandGateway.delegate = null
        migrationAdminCommandGateway.delegate = null
        adminHelpCommandGateway.delegate = null
        reloadCommandGateway.delegate = null
        consentCommandGateway.delegate = null
        val retiring = runtime
        runtime = null
        val stopFailure = runCatching { retiring?.markClosing() }.exceptionOrNull()
        try {
            awaitRuntimeCleanup(cleanup, Duration.ofSeconds(45)) {
                var cleanupFailure = stopFailure
                try {
                    check(bootstrapExecutor.shutdown(Duration.ofSeconds(5))) { "Bootstrap executor did not terminate" }
                } catch (failure: Throwable) {
                    if (cleanupFailure == null) cleanupFailure = failure else cleanupFailure.addSuppressed(failure)
                }
                try { retiring?.close() } catch (failure: Throwable) {
                    if (cleanupFailure == null) cleanupFailure = failure else cleanupFailure.addSuppressed(failure)
                }
                try { coreUuidManager.close() } catch (failure: Throwable) {
                    if (cleanupFailure == null) cleanupFailure = failure else cleanupFailure.addSuppressed(failure)
                }
                try { plugin.resetMessages() } catch (failure: Throwable) {
                    if (cleanupFailure == null) cleanupFailure = failure else cleanupFailure.addSuppressed(failure)
                }
                cleanupFailure?.let { throw it }
            }
        } catch (failure: Throwable) {
            logger.log(java.util.logging.Level.SEVERE, "LoginCoreX runtime cleanup failed", failure)
        }
    }
}

private class RuntimeComponents(
    val sessions: InMemorySessionRegistry,
    val storageExecutor: BoundedTaskExecutor,
    val passwordExecutor: BoundedTaskExecutor,
    val mojangExecutor: BoundedTaskExecutor,
    val migrationExecutor: BoundedTaskExecutor,
    val floodGate: ConnectionFloodGate,
    val usernameBurstGate: UsernameBurstGate,
    val behaviorGate: ConnectionBehaviorGate,
) : AutoCloseable {
    private val timeoutPersistence = RetiringResource<pl.syntaxdevteam.logincorex.security.login.DurableConnectionTimeouts>()
    fun attachTimeoutPersistence(value: pl.syntaxdevteam.logincorex.security.login.DurableConnectionTimeouts) = timeoutPersistence.attach(value)
    @Volatile var apiEvents: BoundedAuthEventBus? = null
    @Volatile var publicApi: RuntimeLoginCoreApi? = null
    @Volatile var consentGate: ConsentGate? = null
    @Volatile var clientChannel: PaperClientAuthenticationChannel? = null
    @Volatile var staffProof: PaperStaffProof? = null
    @Volatile var riskAlerts: OfflineRiskAlerts? = null
    @Volatile var networkLookup: LayeredIpLookup? = null
    private val storage = RetiringResource<JdbcAccountStorage>()
    @Volatile var migrationCoordinator: PremiumMigrationCoordinator? = null
    private var migrationsDrained: CompletableFuture<Void>? = null

    fun markClosing() {
        publicApi?.close()
        apiEvents?.close()
        preJoinListener?.shutdown()
        storage.stopAccepting()
        timeoutPersistence.stopAccepting()
        migrationsDrained = migrationCoordinator?.stopAndDrain()
    }

    fun attachStorage(value: JdbcAccountStorage) = storage.attach(value)
    @Volatile var registrationAttemptGate: RegistrationAttemptGate? = null
    @Volatile var premiumProtocol: StandalonePremiumProtocolInterceptor? = null
    @Volatile var premiumLookup: MojangProfileLookup? = null
    @Volatile var premiumDiagnostic: pl.syntaxdevteam.logincorex.paper.command.PremiumDiagnosticCommand? = null
    @Volatile var preJoinListener: PreJoinConfigurationListener? = null

    override fun close() {
        var failure: Throwable? = null
        fun attempt(action: () -> Unit) {
            try { action() } catch (problem: Throwable) {
                if (failure == null) failure = problem else failure.addSuppressed(problem)
            }
        }
        attempt { publicApi?.close() }
        attempt { apiEvents?.close() }
        attempt { clientChannel?.close() }
        attempt { staffProof?.close() }
        attempt { riskAlerts?.close() }
        attempt { networkLookup?.close() }
        attempt { premiumProtocol?.close() }
        attempt { premiumLookup?.close() }
        attempt {
            check(premiumProtocol?.awaitTermination(Duration.ofSeconds(5)) != false) {
                "Premium diagnostic writer did not terminate"
            }
        }
        attempt { timeoutPersistence.close() }
        sessions.clear()
        consentGate?.clear()
        attempt { migrationsDrained?.get(30, java.util.concurrent.TimeUnit.SECONDS) }
        listOf(migrationExecutor, mojangExecutor, passwordExecutor, storageExecutor).forEach { executor ->
            attempt { check(executor.shutdown(Duration.ofSeconds(5))) { "Runtime executor did not terminate" } }
        }
        attempt { storage.close() }
        floodGate.clear()
        usernameBurstGate.clear()
        behaviorGate.clear()
        registrationAttemptGate?.clear()
        failure?.let { throw it }
    }
}
