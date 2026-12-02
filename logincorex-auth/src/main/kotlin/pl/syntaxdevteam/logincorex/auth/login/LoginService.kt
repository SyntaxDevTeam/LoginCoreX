package pl.syntaxdevteam.logincorex.auth.login

import pl.syntaxdevteam.logincorex.domain.account.AuthAccount
import pl.syntaxdevteam.logincorex.domain.account.AccountUsername
import pl.syntaxdevteam.logincorex.security.audit.SecurityAuditSink
import pl.syntaxdevteam.logincorex.security.audit.SecurityEvent
import pl.syntaxdevteam.logincorex.security.audit.SecurityEventType
import pl.syntaxdevteam.logincorex.security.executor.BoundedTaskExecutor
import pl.syntaxdevteam.logincorex.security.login.LoginAttemptDecision
import pl.syntaxdevteam.logincorex.security.login.LoginAttemptGate
import pl.syntaxdevteam.logincorex.security.password.Argon2PasswordHasher
import pl.syntaxdevteam.logincorex.storage.AccountCredentials
import pl.syntaxdevteam.logincorex.storage.AccountStorage
import java.net.InetAddress
import java.time.Clock
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage

sealed interface LoginResult {
    data class Success(val account: AuthAccount) : LoginResult
    data object InvalidCredentials : LoginResult
    data object AccountLocked : LoginResult
    data object RateLimited : LoginResult
}

data class LockoutPolicy(val threshold: Int = 5, val duration: Duration = Duration.ofMinutes(10)) {
    init { require(threshold > 0 && !duration.isZero && !duration.isNegative) }
}

fun interface OfflineLoginUseCase {
    fun login(username: AccountUsername, sourceAddress: InetAddress, password: CharArray): CompletionStage<LoginResult>
}

class LoginService(
    private val storage: AccountStorage,
    private val hasher: Argon2PasswordHasher,
    private val passwordExecutor: BoundedTaskExecutor,
    private val attemptGate: LoginAttemptGate,
    private val auditSink: SecurityAuditSink,
    private val dummyPasswordHash: String,
    private val lockoutPolicy: LockoutPolicy = LockoutPolicy(),
    private val clock: Clock = Clock.systemUTC(),
) : OfflineLoginUseCase {
    override fun login(username: AccountUsername, sourceAddress: InetAddress, password: CharArray): CompletionStage<LoginResult> =
        verify(username, sourceAddress, password) { credentials, now ->
            storage.recordLoginSuccess(credentials.account.id, sourceAddress, now).thenApply {
                audit(username, sourceAddress, credentials, SecurityEventType.LOGIN_SUCCESS, "PASSWORD")
                LoginResult.Success(credentials.account)
            }
        }

    /** Uses the login limiter and lockout without recording a new login or activating a session. */
    fun verifyForAccountChange(
        username: AccountUsername,
        sourceAddress: InetAddress,
        password: CharArray,
        change: (AccountCredentials) -> CompletionStage<Boolean>,
    ): CompletionStage<LoginResult> = verify(username, sourceAddress, password) { credentials, _ ->
        change(credentials).thenApply { changed ->
            if (changed) LoginResult.Success(credentials.account) else LoginResult.InvalidCredentials
        }
    }

    private fun verify(
        username: AccountUsername,
        sourceAddress: InetAddress,
        password: CharArray,
        onVerified: (AccountCredentials, java.time.Instant) -> CompletionStage<LoginResult>,
    ): CompletionStage<LoginResult> {
        if (attemptGate.evaluate(sourceAddress) != LoginAttemptDecision.ALLOW) {
            password.fill('\u0000')
            audit(username, sourceAddress, null, SecurityEventType.LOGIN_FAILURE, "RATE_LIMITED")
            return CompletableFuture.completedFuture(LoginResult.RateLimited)
        }
        val lookup = try {
            storage.findCredentials(username)
        } catch (failure: Exception) {
            password.fill('\u0000')
            return CompletableFuture.failedFuture(failure)
        }
        return lookup.thenCompose { credentials ->
            val now = clock.instant()
            if (credentials?.lockedUntil?.isAfter(now) == true) {
                password.fill('\u0000')
                audit(username, sourceAddress, credentials, SecurityEventType.LOGIN_FAILURE, "ACCOUNT_LOCKED")
                CompletableFuture.completedFuture(LoginResult.AccountLocked)
            } else {
                verifyAndComplete(username, sourceAddress, password, credentials, now, onVerified)
            }
        }.whenComplete { _, _ -> password.fill('\u0000') }
    }

    private fun verifyAndComplete(
        username: AccountUsername,
        sourceAddress: InetAddress,
        password: CharArray,
        credentials: AccountCredentials?,
        now: java.time.Instant,
        onVerified: (AccountCredentials, java.time.Instant) -> CompletionStage<LoginResult>,
    ): CompletionStage<LoginResult> {
        val verification = passwordExecutor.submit {
            hasher.verify(credentials?.passwordHash ?: dummyPasswordHash, password)
        }
        verification.whenComplete { _, _ -> password.fill('\u0000') }
        return verification.thenCompose { matches ->
            if (matches && credentials != null) {
                onVerified(credentials, now)
            } else if (credentials != null) {
                storage.recordLoginFailure(
                    credentials.account.id, now, lockoutPolicy.threshold, lockoutPolicy.duration,
                ).thenApply { update ->
                    val locked = update.lockedUntil != null
                    audit(username, sourceAddress, credentials, if (locked) SecurityEventType.ACCOUNT_LOCK else SecurityEventType.LOGIN_FAILURE, "INVALID_CREDENTIALS")
                    if (locked) LoginResult.AccountLocked else LoginResult.InvalidCredentials
                }
            } else {
                audit(username, sourceAddress, null, SecurityEventType.LOGIN_FAILURE, "INVALID_CREDENTIALS")
                CompletableFuture.completedFuture(LoginResult.InvalidCredentials)
            }
        }
    }

    private fun audit(
        username: AccountUsername,
        sourceAddress: InetAddress,
        credentials: AccountCredentials?,
        type: SecurityEventType,
        reason: String,
    ) {
        try {
            auditSink.record(SecurityEvent(
                clock.instant(), credentials?.account?.id?.value, credentials?.account?.minecraftUuid,
                username.value, sourceAddress, type, reason,
            ))
        } catch (_: Throwable) {
            // Audit recording is best-effort and must not change the operation outcome.
        }
    }
}
