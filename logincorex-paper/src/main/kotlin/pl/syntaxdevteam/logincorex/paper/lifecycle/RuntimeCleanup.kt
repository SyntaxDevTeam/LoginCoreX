package pl.syntaxdevteam.logincorex.paper.lifecycle

import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/** Paper closes the plugin classloader as soon as onDisable returns. */
internal fun awaitRuntimeCleanup(completion: CompletableFuture<Void>, timeout: Duration, close: () -> Unit) {
    val worker = Thread({
        try {
            close()
            completion.complete(null)
        } catch (failure: Throwable) {
            completion.completeExceptionally(failure)
        }
    }, "logincorex-runtime-cleanup").apply { isDaemon = true }

    try {
        worker.start()
        completion.get(timeout.toNanos(), TimeUnit.NANOSECONDS)
    } catch (failure: ExecutionException) {
        throw failure.cause ?: failure
    } catch (failure: TimeoutException) {
        val timeoutFailure = IllegalStateException("Runtime cleanup exceeded ${timeout.toSeconds()} seconds; restart required", failure)
        completion.completeExceptionally(timeoutFailure)
        worker.interrupt()
        throw timeoutFailure
    } catch (failure: InterruptedException) {
        completion.completeExceptionally(failure)
        worker.interrupt()
        Thread.currentThread().interrupt()
        throw failure
    } catch (failure: Throwable) {
        completion.completeExceptionally(failure)
        throw failure
    }
}
