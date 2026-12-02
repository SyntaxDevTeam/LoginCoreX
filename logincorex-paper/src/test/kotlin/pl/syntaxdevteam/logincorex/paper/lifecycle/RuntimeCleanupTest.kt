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

    @Test fun `timeout does not mark a running cleanup as finished`() {
        val cleanup = CompletableFuture<Void>()
        val release = CountDownLatch(1)
        try {
            assertFailsWith<TimeoutException> {
                awaitRuntimeCleanup(cleanup, Duration.ofMillis(20)) {
                    check(release.await(10, TimeUnit.SECONDS))
                }
            }
            assertFalse(cleanup.isDone)
        } finally {
            release.countDown()
        }
        cleanup.get(5, TimeUnit.SECONDS)
        assertFalse(cleanup.isCompletedExceptionally)
    }
}
