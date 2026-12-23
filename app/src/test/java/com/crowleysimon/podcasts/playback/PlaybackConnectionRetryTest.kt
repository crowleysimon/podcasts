package com.crowleysimon.podcasts.playback

import android.content.Context
import androidx.media3.session.MediaController
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import com.crowleysimon.podcasts.testing.RecordingLog
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
class PlaybackConnectionRetryTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val context: Context = mock(Context::class.java)

    @Test
    fun `exhausted retries do not poison a later command`() = kotlinx.coroutines.test.runTest {
        val log = RecordingLog()
        val builds = AtomicInteger()
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val connection = TestConnection(scope, UnconfinedTestDispatcher(testScheduler), log) {
            if (builds.incrementAndGet() <= 3) {
                Futures.immediateFailedFuture(IllegalStateException("not ready"))
            } else {
                Futures.immediateFuture(mockController())
            }
        }
        assertEquals(null, withTimeout(10_000) { connection.withController { null } })
        assertEquals(3, builds.get())
        assertTrue(log.read().contains("gave up after 3"))

        assertEquals(true, withTimeout(5_000) { connection.withController { true } })
        assertEquals(4, builds.get())
        connection.release()
        scope.cancel()
    }

    @Test
    fun `commands arriving while disconnected share one in-flight connection`() = kotlinx.coroutines.test.runTest {
        val builds = AtomicInteger()
        val pending = SettableFuture.create<MediaController>()
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val connection = TestConnection(scope, UnconfinedTestDispatcher(testScheduler)) {
            builds.incrementAndGet()
            pending
        }
        val first = scope.async { connection.withController { true } }
        val second = scope.async { connection.withController { true } }
        awaitWithTimeout { builds.get() == 1 }
        pending.set(mockController())
        assertEquals(true, withTimeout(5_000) { first.await() })
        assertEquals(true, withTimeout(5_000) { second.await() })
        assertEquals(1, builds.get())
        connection.release()
        scope.cancel()
    }

    @Test
    fun `a stale async result cannot replace a newer connection`() = kotlinx.coroutines.test.runTest {
        val builds = AtomicInteger()
        val stale = SettableFuture.create<MediaController>()
        val replacement = mockController()
        val scope = CoroutineScope(SupervisorJob() + UnconfinedTestDispatcher(testScheduler))
        val connection = TestConnection(scope, UnconfinedTestDispatcher(testScheduler)) {
            if (builds.incrementAndGet() == 1) stale
            else Futures.immediateFuture(replacement)
        }
        scope.async { connection.withController { true } }
        awaitWithTimeout { builds.get() == 1 }
        connection.release()
        stale.set(mockController())

        assertSame(replacement, withTimeout(5_000) { connection.withController { it } })
        assertEquals(2, builds.get())
        connection.release()
        scope.cancel()
    }

    private suspend fun awaitWithTimeout(condition: () -> Boolean) {
        withTimeout(10_000) { while (!condition()) delay(5) }
    }

    private fun mockController(): MediaController = mock(MediaController::class.java, RETURNS_DEEP_STUBS)

    private inner class TestConnection(
        scope: CoroutineScope,
        dispatcher: CoroutineDispatcher,
        log: DiagnosticLog = DiagnosticLog.NoOp,
        private val build: () -> ListenableFuture<MediaController>,
    ) : PlaybackConnection(context, scope, log, dispatcher) {
        override fun buildController(): ListenableFuture<MediaController> = build()
        override fun controllerIsConnected(controller: MediaController): Boolean = true
        override fun releaseControllerFuture(future: ListenableFuture<MediaController>) = Unit
        override fun releaseController(controller: MediaController) = Unit
        override fun attachConnectionCallback(
            future: ListenableFuture<MediaController>,
            requestedGeneration: Long,
        ) {
            future.addListener(
                { handleConnectionResult(future, requestedGeneration) },
                Runnable::run,
            )
        }
    }
}
