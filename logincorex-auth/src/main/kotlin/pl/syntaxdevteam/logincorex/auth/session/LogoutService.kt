package pl.syntaxdevteam.logincorex.auth.session

import pl.syntaxdevteam.logincorex.domain.session.ConnectionId
import pl.syntaxdevteam.logincorex.security.audit.SecurityAuditSink
import pl.syntaxdevteam.logincorex.security.audit.SecurityEvent
import pl.syntaxdevteam.logincorex.security.audit.SecurityEventType
import java.time.Clock

enum class LogoutResult { LOGGED_OUT, NOT_ACTIVE, NOT_OFFLINE_ACCOUNT }

class LogoutService(
    private val sessions: SessionRegistry,
    private val auditSink: SecurityAuditSink,
    private val clock: Clock = Clock.systemUTC(),
) {
    fun logout(connectionId: ConnectionId): LogoutResult {
        val session = sessions.get(connectionId) ?: return LogoutResult.NOT_ACTIVE
        val accountId = session.accountId
        if (accountId == null) {
            return LogoutResult.NOT_OFFLINE_ACCOUNT
        }
        sessions.disconnect(connectionId, session.sessionNonce) ?: return LogoutResult.NOT_ACTIVE
        val _ = runCatching {
            auditSink.record(SecurityEvent(
                clock.instant(), accountId.value, session.minecraftUuid, session.username.value,
                session.sourceAddress, SecurityEventType.SESSION_INVALIDATED, "PLAYER_LOGOUT",
            ))
        }
        return LogoutResult.LOGGED_OUT
    }
}
