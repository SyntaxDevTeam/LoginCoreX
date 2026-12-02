package pl.syntaxdevteam.logincorex.paper.lifecycle

import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.test.*

class RuntimeCleanupTest {
    @Test fun `successful cleanup completes the maintenance future`() {
        val cleanup = CompletableFuture<Void>()
        val caller = Thread.currentThread()
        awaitRuntimeCleanup(cleanup, Duration.ofSeconds(5)) {
            assertNotSame(caller, Thread.currentThread())
        }
        assertTrue(cleanup.isDone)
        assertFalse(cleanup.isCompletedExceptionally)
    }

    @Test fun `cleanup failure is propagated and keeps maintenance closed`() {
        val cleanup = CompletableFuture<Void>()
        val failure = IllegalStateException("cleanup failed")
        val thrown = assertFailsWith<IllegalStateException> {
            awaitRuntimeCleanup(cleanup, Duration.ofSeconds(5)) { throw failure }
        }
        assertSame(failure, thrown)
        assertTrue(cleanup.isCompletedExceptionally)
    }

    @Test fun `timeout interrupts cleanup and permanently fails the maintenance future`() {
        val cleanup = CompletableFuture<Void>()
        val release = CountDownLatch(1)
        val interrupted = CountDownLatch(1)
        val worker = CompletableFuture<Thread>()
        try {
            val failure = assertFailsWith<IllegalStateException> {
                awaitRuntimeCleanup(cleanup, Duration.ofMillis(100)) {
                    worker.complete(Thread.currentThread())
                    try {
                        check(release.await(10, TimeUnit.SECONDS))
                    } catch (_: InterruptedException) {
                        interrupted.countDown()
                        // Even a cleanup that handles interruption and returns normally
                        // must not reopen the maintenance gate after a timeout.
                    }
                }
            }
            assertIs<TimeoutException>(failure.cause)
            assertTrue(cleanup.isCompletedExceptionally)
            assertTrue(interrupted.await(5, TimeUnit.SECONDS), "Cleanup worker was not interrupted")
            val cleanupThread = worker.get(5, TimeUnit.SECONDS)
            cleanupThread.join(5000)
            assertFalse(cleanupThread.isAlive)
            assertTrue(cleanup.isCompletedExceptionally)
            val completionFailure = assertFailsWith<java.util.concurrent.ExecutionException> {
                cleanup.get(5, TimeUnit.SECONDS)
            }
            assertSame(failure, completionFailure.cause)
        } finally {
            release.countDown()
        }
    }
}
