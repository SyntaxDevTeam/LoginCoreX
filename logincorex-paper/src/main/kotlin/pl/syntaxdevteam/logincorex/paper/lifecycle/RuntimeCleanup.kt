package pl.syntaxdevteam.logincorex.paper.lifecycle

import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/**
 * Retire the runtime off the server thread, waiting at most [timeout] for shutdown.
 * The maintenance gate's future remains pending after a timeout until cleanup
 * actually completes; failed cleanup must never be reported as successful.
 */
internal fun awaitRuntimeCleanup(
    cleanup: CompletableFuture<Void>,
    timeout: Duration,
    action: () -> Unit,
) {
    require(!timeout.isNegative && !timeout.isZero) { "Cleanup timeout must be positive" }
    try {
        Thread({
            try {
                action()
                cleanup.complete(null)
            } catch (failure: Throwable) {
                cleanup.completeExceptionally(failure)
            }
        }, "logincorex-runtime-cleanup").apply { isDaemon = true }.start()
    } catch (failure: Throwable) {
        cleanup.completeExceptionally(failure)
        throw failure
    }
    try {
        cleanup.get(timeout.toNanos(), TimeUnit.NANOSECONDS)
    } catch (failure: InterruptedException) {
        Thread.currentThread().interrupt()
        throw failure
    } catch (failure: ExecutionException) {
        throw (failure.cause ?: failure)
    }
}
