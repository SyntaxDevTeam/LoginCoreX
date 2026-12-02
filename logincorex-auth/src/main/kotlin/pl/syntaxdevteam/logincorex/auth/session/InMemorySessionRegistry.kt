package pl.syntaxdevteam.logincorex.auth.session

import pl.syntaxdevteam.logincorex.domain.account.AccountId
import pl.syntaxdevteam.logincorex.domain.account.IdentityType
import pl.syntaxdevteam.logincorex.domain.session.AuthSession
import pl.syntaxdevteam.logincorex.domain.session.AuthenticationMethod
import pl.syntaxdevteam.logincorex.domain.session.ConnectionId
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference

class InMemorySessionRegistry(
    private val observe: (AuthSession) -> Unit = {},
) : SessionRegistry {
    private fun observed(session: AuthSession) {
        try {
            observe(session)
        } catch (_: Throwable) {
            // Observers must not interfere with session state changes.
        }
    }
    private val sessions = ConcurrentHashMap<ConnectionId, AtomicReference<AuthSession>>()
    private val activeAccounts = ConcurrentHashMap<AccountId, ConnectionId>()
    private val activeMinecraftIds = ConcurrentHashMap<UUID, ConnectionId>()

    // Physical connections share the offline UUID as their key on Paper.
    private val accountRetirements = mutableSetOf<ConnectionId>()

    @Synchronized
    fun beginAccountRetirement(session: AuthSession): Boolean =
        get(session.connectionId) === session && session.isActive() && accountRetirements.add(session.connectionId)

    @Synchronized
    fun finishAccountRetirement(session: AuthSession, committed: Boolean) {
        if (committed) disconnect(session.connectionId, session.sessionNonce)
        accountRetirements.remove(session.connectionId)
    }

    @Synchronized
    override fun create(session: AuthSession): Boolean =
        session.connectionId !in accountRetirements && sessions.putIfAbsent(session.connectionId, AtomicReference(session)) == null

    override fun get(connectionId: ConnectionId): AuthSession? = sessions[connectionId]?.get()

    override fun getActive(minecraftUuid: UUID): AuthSession? =
        activeMinecraftIds[minecraftUuid]?.let(::get)?.takeIf { it.isActive() }

    @Synchronized
    override fun enterPreAuth(connectionId: ConnectionId): AuthSession =
        update(connectionId, AuthSession::enterPreAuth)

    @Synchronized
    override fun activate(
        connectionId: ConnectionId,
        accountId: AccountId,
        minecraftUuid: UUID,
        identityType: IdentityType,
        authenticationMethod: AuthenticationMethod,
        authenticatedAt: Instant,
        expiresAt: Instant?,
        expectedSessionNonce: UUID?,
    ): AuthSession {
        val ref = sessions[connectionId] ?: throw UnknownSessionException(connectionId)
        synchronized(ref) {
            if (expectedSessionNonce != null && ref.get().sessionNonce != expectedSessionNonce) {
                throw StaleConnectionSessionException(connectionId)
            }
            val activated = ref.get().activate(
                accountId,
                minecraftUuid,
                identityType,
                authenticationMethod,
                authenticatedAt,
                expiresAt,
            )
            val owningConnection = activeAccounts.putIfAbsent(accountId, connectionId)
            if (owningConnection != null && owningConnection != connectionId) {
                throw SessionAlreadyActiveException(accountId)
            }
            val owningMinecraftConnection = activeMinecraftIds.putIfAbsent(minecraftUuid, connectionId)
            if (owningMinecraftConnection != null && owningMinecraftConnection != connectionId) {
                activeAccounts.remove(accountId, connectionId)
                throw IllegalStateException("Minecraft UUID $minecraftUuid already has an active session")
            }
            ref.set(activated)
            return activated
        }
    }

    @Synchronized
    override fun disconnect(connectionId: ConnectionId, expectedSessionNonce: UUID?): AuthSession? {
        val ref = sessions[connectionId] ?: return null
        synchronized(ref) {
            val current = ref.get()
            if (expectedSessionNonce != null && current.sessionNonce != expectedSessionNonce) return null
            val disconnected = current.disconnect()
            ref.set(disconnected)
            current.accountId?.let { activeAccounts.remove(it, connectionId) }
            current.minecraftUuid?.let { activeMinecraftIds.remove(it, connectionId) }
            sessions.remove(connectionId, ref)
            observed(disconnected)
            return disconnected
        }
    }

    @Synchronized
    override fun clear() {
        sessions.clear()
        activeAccounts.clear()
        activeMinecraftIds.clear()
        accountRetirements.clear()
    }

    override fun size(): Int = sessions.size

    private fun update(connectionId: ConnectionId, transition: (AuthSession) -> AuthSession): AuthSession {
        val ref = sessions[connectionId] ?: throw UnknownSessionException(connectionId)
        synchronized(ref) {
            val current = ref.get()
            val updated = transition(current)
            ref.set(updated)
            observed(updated)
            return updated
        }
    }
}
