package pl.syntaxdevteam.logincorex.paper.premium

import io.papermc.paper.adventure.PaperAdventure
import net.kyori.adventure.text.Component
import net.minecraft.network.Connection
import net.minecraft.network.protocol.login.ClientboundHelloPacket
import net.minecraft.network.protocol.login.ClientboundLoginDisconnectPacket
import net.minecraft.network.protocol.login.ServerboundHelloPacket
import net.minecraft.server.MinecraftServer
import net.minecraft.server.network.ServerLoginPacketListenerImpl
import pl.syntaxdevteam.logincorex.integrations.mojang.MojangProfileIdentityLookup
import pl.syntaxdevteam.logincorex.integrations.mojang.MojangProfileLookupResult
import pl.syntaxdevteam.logincorex.paper.security.PaperLoginCheapGuard
import pl.syntaxdevteam.logincorex.paper.security.PaperLoginGuardDecision
import pl.syntaxdevteam.logincorex.paper.premium.PremiumHandshakeDiagnostics.Event
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.function.Consumer

/** Selects vanilla online authentication per connection while the server remains in offline mode. */
internal class StandalonePremiumLoginListener(
    private val minecraftServer: MinecraftServer,
    connection: Connection,
    transferred: Boolean,
    private val premiumLookup: MojangProfileIdentityLookup,
    private val cheapGuard: PaperLoginCheapGuard,
    private val capacity: PremiumHandshakeCapacity,
    private val sessionWorkers: java.util.concurrent.ExecutorService,
    private val sessionHttp: MojangSessionHttpClient,
    private val unavailableMessage: Component,
    private val rateLimitedMessage: Component,
    private val overloadedMessage: Component,
    private val invalidSessionMessage: Component,
    private val sessionUnavailableMessage: Component,
    private val diagnostics: PremiumHandshakeDiagnostics.Trace?,
    private val onFailure: Consumer<Throwable>,
) : ServerLoginPacketListenerImpl(minecraftServer, connection, transferred) {
    private val lookupStarted = AtomicBoolean()
    private val capacityHeld = AtomicBoolean()
    private val premiumAuthenticationAttempted = AtomicBoolean()

    private val timeoutRecorded = AtomicBoolean()
    private val lookupCompleted = AtomicBoolean()
    private var expectedPremiumUuid: UUID? = null
    private var admittedAddress: java.net.InetAddress? = null

    private var previousState: State? = null

    override fun handleHello(packet: ServerboundHelloPacket) {
        if (!lookupStarted.compareAndSet(false, true)) {
            diagnostics?.record(Event.INVALID_HELLO)
            disconnect(PaperAdventure.asVanilla(unavailableMessage))
            return
        }
        diagnostics?.record(Event.START)
        val sourceAddress = (connection.channel.remoteAddress() as? InetSocketAddress)?.address
        if (sourceAddress == null) {
            diagnostics?.record(Event.INVALID_HELLO)
            disconnect(PaperAdventure.asVanilla(unavailableMessage))
            return
        }
        val guardResult = cheapGuard.evaluateProtocol(sourceAddress, packet.name())
        if (guardResult.decision != PaperLoginGuardDecision.ALLOW) {
            diagnostics?.record(Event.GUARD_DENIED, guard = guardResult.decision)
            val message = if (guardResult.decision == PaperLoginGuardDecision.DENY_INVALID_USERNAME) {
                unavailableMessage
            } else {
                if (guardResult.decision == PaperLoginGuardDecision.DENY_SUSPICIOUS)
                    cheapGuard.timeoutMessage?.invoke(0) ?: rateLimitedMessage
                else rateLimitedMessage
            }
            disconnect(PaperAdventure.asVanilla(message))
            return
        }
        val username = guardResult.username ?: run {
            disconnect(PaperAdventure.asVanilla(unavailableMessage))
            return
        }
        admittedAddress = sourceAddress
        diagnostics?.record(Event.LOOKUP_START)
        premiumLookup.lookupProfile(username).whenComplete { result, failure ->
            connection.channel.eventLoop().execute {
                if (!connection.isConnected || connection.packetListener !== this) {
                    diagnostics?.record(Event.LATE_LOOKUP)
                    return@execute
                }
                if (failure != null || result == null) {
                    diagnostics?.record(Event.LOOKUP_UNAVAILABLE)
                    failure?.let(onFailure::accept)
                    disconnect(PaperAdventure.asVanilla(unavailableMessage))
                    return@execute
                }
                lookupCompleted.set(true)
                when (result) {
                    MojangProfileLookupResult.NotPremium -> {
                        diagnostics?.record(Event.LOOKUP_OFFLINE, terminalEvent = true)
                        super.handleHello(packet)
                    }
                    is MojangProfileLookupResult.Premium -> {
                        diagnostics?.record(Event.LOOKUP_PREMIUM)
                        beginPremiumAuthentication(packet, result.minecraftUuid)
                    }
                    MojangProfileLookupResult.Unavailable -> {
                        diagnostics?.record(Event.LOOKUP_UNAVAILABLE)
                        beginPremiumAuthentication(packet, expectedUuid = null)
                    }
                }
            }
        }
    }

    private fun beginPremiumAuthentication(packet: ServerboundHelloPacket, expectedUuid: UUID?) {
        expectedPremiumUuid = expectedUuid
        premiumAuthenticationAttempted.set(true)
        if (!capacity.tryAcquire(withoutLookup = expectedUuid == null)) {
            diagnostics?.record(Event.CAPACITY_DENIED)
            disconnect(PaperAdventure.asVanilla(overloadedMessage))
            return
        }
        requestedUuid = packet.profileId()
        requestedUsername = packet.name()
        state = State.KEY
        capacityHeld.set(true)
        diagnostics?.record(Event.SLOT_ACQUIRED)
        connection.send(
            ClientboundHelloPacket(
                "",
                minecraftServer.keyPair.public.encoded,
                challengeBytes(),
                true,
            ),
        )
    }

    override fun handleKey(packet: net.minecraft.network.protocol.login.ServerboundKeyPacket) {
        check(state == State.KEY && premiumAuthenticationAttempted.get()) { "Unexpected key packet" }
        val digest: String
        try {
            val privateKey = minecraftServer.keyPair.private
            check(packet.isChallengeValid(challengeBytes(), privateKey)) { "Protocol error" }
            val secret = packet.getSecretKey(privateKey)
            digest = java.math.BigInteger(net.minecraft.util.Crypt.digestData("", minecraftServer.keyPair.public, secret)).toString(16)
            state = State.AUTHENTICATING
            connection.setEncryptionKey(secret)
        } catch (failure: net.minecraft.util.CryptException) {
            throw IllegalStateException("Protocol error", failure)
        }
        val started = System.nanoTime()
        val expectedUuid = expectedPremiumUuid
        val username = checkNotNull(requestedUsername)
        val finished = AtomicBoolean()
        val timeoutPhase = AtomicReference(Event.SESSION_REQUEST_TIMEOUT)
        val deadlineRef = java.util.concurrent.atomic.AtomicReference<java.util.concurrent.ScheduledFuture<*>?>()
        val taskRef = java.util.concurrent.atomic.AtomicReference<java.util.concurrent.Future<*>?>()
        val closeListener = io.netty.channel.ChannelFutureListener {
            finished.set(true)
            deadlineRef.getAndSet(null)?.cancel(false)
            taskRef.getAndSet(null)?.cancel(true)
        }
        fun cleanup() {
            deadlineRef.getAndSet(null)?.cancel(false)
            connection.channel.closeFuture().removeListener(closeListener)
            taskRef.set(null)
        }
        val task = java.util.concurrent.FutureTask {
            fun active() = !finished.get() && connection.isConnected &&
                connection.packetListener === this && state == State.AUTHENTICATING && !sessionWorkers.isShutdown
            fun fail(reason: Component) {
                connection.channel.eventLoop().execute {
                    if (finished.compareAndSet(false, true)) {
                        cleanup()
                        if (connection.isConnected && connection.packetListener === this && state == State.AUTHENTICATING) {
                            disconnect(PaperAdventure.asVanilla(reason))
                        }
                    }
                }
            }
            try {
                val address = if (minecraftServer.preventProxyConnections) {
                    (connection.remoteAddress as? InetSocketAddress)?.address
                } else null
                val result = PremiumSessionVerification().verify(started, ::active,
                    onRetry = { diagnostics?.record(Event.SESSION_RETRY) },
                ) {
                    val remaining = PremiumSessionVerification.TIMEOUT_NANOS - (System.nanoTime() - started)
                    sessionHttp.verify(username, digest, address, remaining)
                }
                if (result == null) {
                    diagnostics?.record(Event.NATIVE_DENIED)
                    fail(invalidSessionMessage)
                } else {
                    val verified = result
                    val proof = StandalonePremiumSessionProof(verified.id(), verified.name())
                    if (!proof.matches(expectedUuid ?: proof.uuid, username)) {
                        diagnostics?.record(Event.NATIVE_DENIED)
                        fail(invalidSessionMessage)
                        return@FutureTask
                    }
                    // Keep Paper's async/sync pre-login events and profile transformations.
                    // Never replay these events when retrying a service request.
                    if (active()) {
                        timeoutPhase.set(Event.PRE_LOGIN_TIMEOUT)
                        val profile = PRE_LOGIN_EVENTS.invoke(this, verified) as com.mojang.authlib.GameProfile
                        timeoutPhase.set(Event.VERIFICATION_HANDOFF_TIMEOUT)
                        connection.channel.eventLoop().execute {
                            if (active() && System.nanoTime() - started < PremiumSessionVerification.TIMEOUT_NANOS &&
                                finished.compareAndSet(false, true)) {
                                cleanup()
                                if (!proof.matches(profile.id(), profile.name())) {
                                    diagnostics?.record(Event.NATIVE_DENIED)
                                    disconnect(PaperAdventure.asVanilla(invalidSessionMessage))
                                    return@execute
                                }
                                StandalonePremiumSessionProof.record(connection.channel, proof)
                                minecraftServer.serverActivityMonitor.reportLoginActivity()
                                authenticatedProfile = profile
                                state = State.VERIFYING
                            }
                        }
                    }
                }
            } catch (_: java.util.concurrent.CancellationException) {
                // Disconnect, deadline or shutdown owns the terminal result.
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (_: Exception) {
                // Includes exhausted service failures, deadline and pre-login errors: fail closed.
                diagnostics?.record(Event.SESSION_ERROR)
                fail(sessionUnavailableMessage)
            }
        }
        taskRef.set(task)
        val deadline = connection.channel.eventLoop().schedule({
            if (finished.compareAndSet(false, true)) {
                diagnostics?.record(Event.TIMEOUT)
                diagnostics?.record(timeoutPhase.get())
                task.cancel(true)
                cleanup()
                if (connection.isConnected && connection.packetListener === this && state == State.AUTHENTICATING) {
                    disconnect(PaperAdventure.asVanilla(sessionUnavailableMessage))
                }
            }
        }, PremiumSessionVerification.TIMEOUT_SECONDS, java.util.concurrent.TimeUnit.SECONDS)
        deadlineRef.set(deadline)
        connection.channel.closeFuture().addListener(closeListener)
        try {
            sessionWorkers.execute(task)
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            finished.set(true)
            cleanup()
            task.cancel(false)
            disconnect(PaperAdventure.asVanilla(overloadedMessage))
        }
    }

    override fun tick() {
        super.tick()
        if (state != previousState) {
            // Only an enum transition is counted, never arbitrary packet or exception content.
            diagnostics?.record(Event.NATIVE_STATE, state = PremiumHandshakeDiagnostics.NativeState.valueOf(state.name))
            previousState = state
        }
        if (capacityHeld.get() && state != State.KEY && state != State.AUTHENTICATING) {
            releaseCapacity()
            diagnostics?.record(Event.NATIVE_VERIFIED, terminalEvent = true)
        }
        if (!connection.isConnected) releaseCapacity()
    }

    override fun onDisconnect(details: net.minecraft.network.DisconnectionDetails) {
        releaseCapacity()
        diagnostics?.record(Event.DISCONNECTED, terminalEvent = true)
        super.onDisconnect(details)
    }

    private fun releaseCapacity() {
        if (capacityHeld.compareAndSet(true, false)) {
            capacity.release(withoutLookup = expectedPremiumUuid == null)
            diagnostics?.record(Event.SLOT_RELEASED)
        }
    }

    internal fun rewriteDisconnect(packet: ClientboundLoginDisconnectPacket): java.util.concurrent.CompletionStage<ClientboundLoginDisconnectPacket> {
        fun completed(value: ClientboundLoginDisconnectPacket) = java.util.concurrent.CompletableFuture.completedFuture(value)
        val key = (packet.reason().contents as? net.minecraft.network.chat.contents.TranslatableContents)?.key
        if (key == "multiplayer.disconnect.slow_login") {
            diagnostics?.record(Event.TIMEOUT)
            // Service work is not client abuse. Count only completed lookup / client handshake waits.
            if (lookupCompleted.get() && state != State.AUTHENTICATING &&
                timeoutRecorded.compareAndSet(false, true)) {
                val address = admittedAddress
                val durable = cheapGuard.durableTimeouts
                if (address != null && durable != null) {
                    return durable.timeout(address).thenApply { remaining ->
                        val message = remaining?.let { cheapGuard.timeoutMessage?.invoke(it) }
                        if (message == null) packet else ClientboundLoginDisconnectPacket(PaperAdventure.asVanilla(message))
                    }
                }
            }
        }
        if (!premiumAuthenticationAttempted.get()) return completed(packet)
        if (key == "multiplayer.disconnect.unverified_username") diagnostics?.record(Event.NATIVE_DENIED)
        val reason = replaceInvalidPremiumSessionReason(packet.reason(), invalidSessionMessage)
        return completed(if (reason === packet.reason()) packet else ClientboundLoginDisconnectPacket(reason))
    }

    private fun challengeBytes(): ByteArray = CHALLENGE_FIELD.get(this) as ByteArray

    internal companion object {
        fun verifyNativeCompatibility() {
            check(PRE_LOGIN_EVENTS.returnType == com.mojang.authlib.GameProfile::class.java)
            check(CHALLENGE_FIELD.type == ByteArray::class.java)
            StandalonePremiumSessionProof.verifyNativeCompatibility()
        }
        // Resolve eagerly: incompatible Paper builds must fail initialization, never skip events.
        val PRE_LOGIN_EVENTS: java.lang.reflect.Method = ServerLoginPacketListenerImpl::class.java
            .getDeclaredMethod("callPlayerPreLoginEvents", com.mojang.authlib.GameProfile::class.java)
            .also { it.isAccessible = true }
        val CHALLENGE_FIELD: java.lang.reflect.Field = ServerLoginPacketListenerImpl::class.java.declaredFields
            .single { it.type == ByteArray::class.java }
            .also { it.isAccessible = true }
    }
}

internal fun replaceInvalidPremiumSessionReason(
    original: net.minecraft.network.chat.Component,
    replacement: Component,
): net.minecraft.network.chat.Component {
    val translation = original.contents as? net.minecraft.network.chat.contents.TranslatableContents
    return if (translation?.key == "multiplayer.disconnect.unverified_username") {
        PaperAdventure.asVanilla(replacement)
    } else {
        original
    }
}
