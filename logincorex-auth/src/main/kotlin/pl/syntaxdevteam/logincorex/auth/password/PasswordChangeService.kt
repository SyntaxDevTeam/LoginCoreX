package pl.syntaxdevteam.logincorex.auth.password

import pl.syntaxdevteam.logincorex.auth.registration.PasswordPolicy
import pl.syntaxdevteam.logincorex.domain.account.AccountId
import pl.syntaxdevteam.logincorex.domain.account.AccountUsername
import pl.syntaxdevteam.logincorex.security.audit.SecurityAuditSink
import pl.syntaxdevteam.logincorex.security.audit.SecurityEvent
import pl.syntaxdevteam.logincorex.security.audit.SecurityEventType
import pl.syntaxdevteam.logincorex.security.executor.BoundedTaskExecutor
import pl.syntaxdevteam.logincorex.security.password.Argon2PasswordHasher
import pl.syntaxdevteam.logincorex.storage.AccountStorage
import java.net.InetAddress
import java.time.Clock
import java.util.concurrent.CompletionStage

enum class PasswordChangeResult { CHANGED, INVALID_CURRENT_PASSWORD, ACCOUNT_NOT_FOUND, NOT_OFFLINE_ACCOUNT, CONCURRENT_CHANGE }

class PasswordChangeService(
    private val storage: AccountStorage,
    private val hasher: Argon2PasswordHasher,
    private val passwordExecutor: BoundedTaskExecutor,
    private val passwordPolicy: PasswordPolicy,
    private val auditSink: SecurityAuditSink,
    private val clock: Clock = Clock.systemUTC(),
) {
    fun changeOwnPassword(
        username: AccountUsername,
        sourceAddress: InetAddress,
        currentPassword: CharArray,
        newPassword: CharArray,
    ): CompletionStage<PasswordChangeResult> {
        try {
            passwordPolicy.validate(newPassword)
        } catch (failure: Throwable) {
            currentPassword.fill('\u0000')
            newPassword.fill('\u0000')
            throw failure
        }
        val operation: CompletionStage<PasswordChangeResult> = storage.findCredentials(username).thenCompose { credentials ->
            if (credentials == null) {
                currentPassword.fill('\u0000')
                newPassword.fill('\u0000')
                completed(PasswordChangeResult.ACCOUNT_NOT_FOUND)
            } else {
                passwordExecutor.submit {
                    if (!hasher.verify(credentials.passwordHash, currentPassword)) {
                        newPassword.fill('\u0000')
                        null
                    } else {
                        hasher.hash(newPassword)
                    }
                }.thenCompose { newHash ->
                    if (newHash == null) completed(PasswordChangeResult.INVALID_CURRENT_PASSWORD)
                    else storage.replacePasswordHash(credentials.account.id, credentials.passwordHash, newHash).thenApply { replaced ->
                        if (!replaced) PasswordChangeResult.CONCURRENT_CHANGE
                        else {
                            audit(credentials.account.id, username, sourceAddress, SecurityEventType.PASSWORD_CHANGE)
                            PasswordChangeResult.CHANGED
                        }
                    }
                }
            }
        }
        return operation.whenComplete { _, _ ->
            currentPassword.fill('\u0000')
            newPassword.fill('\u0000')
        }
    }

    fun setPasswordByAdministrator(
        username: AccountUsername,
        sourceAddress: InetAddress,
        newPassword: CharArray,
    ): CompletionStage<PasswordChangeResult> {
        try {
            passwordPolicy.validate(newPassword)
        } catch (failure: Throwable) {
            newPassword.fill('\u0000')
            throw failure
        }
        val operation: CompletionStage<PasswordChangeResult> = storage.findCredentials(username).thenCompose { credentials ->
            if (credentials == null) {
                newPassword.fill('\u0000')
                storage.findByUsername(username).thenApply { account ->
                    if (account == null) PasswordChangeResult.ACCOUNT_NOT_FOUND else PasswordChangeResult.NOT_OFFLINE_ACCOUNT
                }
            } else {
                passwordExecutor.submit { hasher.hash(newPassword) }.thenCompose { newHash ->
                    storage.replacePasswordHash(credentials.account.id, null, newHash).thenApply { replaced ->
                        if (!replaced) PasswordChangeResult.CONCURRENT_CHANGE
                        else {
                            audit(credentials.account.id, username, sourceAddress, SecurityEventType.ADMIN_PASSWORD_RESET)
                            PasswordChangeResult.CHANGED
                        }
                    }
                }
            }
        }
        return operation.whenComplete { _, _ -> newPassword.fill('\u0000') }
    }

    private fun audit(accountId: AccountId, username: AccountUsername, address: InetAddress, type: SecurityEventType) {
        try {
            auditSink.record(SecurityEvent(clock.instant(), accountId.value, null, username.value, address, type, type.name))
        } catch (_: Throwable) {
            // Audit recording is best-effort and must not change the operation outcome.
        }
    }

    private fun completed(result: PasswordChangeResult): CompletionStage<PasswordChangeResult> =
        java.util.concurrent.CompletableFuture.completedFuture(result)
}
