package com.crowleysimon.podcasts.testing

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaController
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.SessionToken
import androidx.media3.test.utils.robolectric.RobolectricUtil
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackService
import com.google.common.base.Supplier
import com.google.common.util.concurrent.ListenableFuture
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController

@OptIn(UnstableApi::class)
class PlaybackServiceRule : TestWatcher() {
    private val playbackThread = HandlerThread("test-playback")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var serviceController: ServiceController<PlaybackService>? = null
    private var browser: MediaBrowser? = null

    override fun starting(description: Description) {
        playbackThread.start()
        TestPlaybackLooper.looper = playbackThread.looper
    }

    override fun finished(description: Description) {
        browser?.release()
        serviceController?.destroy()
        browser = null
        serviceController = null
        TestPlaybackLooper.looper = null
        scope.cancel()
        playbackThread.quitSafely()
    }

    fun registerService() {
        if (serviceController != null) return
        val context = ApplicationProvider.getApplicationContext<Context>()
        val component = ComponentName(context, PlaybackService::class.java)
        val created = Robolectric.buildService(PlaybackService::class.java).create()
        val binder = created.get().onBind(
            Intent(MediaLibraryService.SERVICE_INTERFACE).setComponent(component),
        )
        shadowOf(context as Application)
            .setComponentNameAndServiceForBindService(component, binder)
        serviceController = created
    }

    fun destroyService() {
        serviceController?.destroy()
        serviceController = null
    }

    fun connectBrowser(): MediaBrowser {
        registerService()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val component = ComponentName(context, PlaybackService::class.java)
        val future = MediaBrowser.Builder(context, SessionToken(context, component)).buildAsync()
        return await(future).also { browser = it }
    }

    fun <T> await(future: ListenableFuture<T>): T {
        RobolectricUtil.runMainLooperUntil(Supplier { future.isDone })
        return future.get()
    }

    fun <T> withController(
        connection: PlaybackConnection,
        block: suspend (MediaController) -> T,
    ): T? {
        val result = CompletableFuture<T?>()
        scope.launch {
            try {
                result.complete(connection.withController(block))
            } catch (throwable: Throwable) {
                result.completeExceptionally(throwable)
            }
        }
        shadowOf(Looper.getMainLooper()).idle()
        if (!result.isDone) {
            check(pumpUntil { result.isDone }) { "the controller call timed out" }
        }
        return result.get()
    }

    fun releaseConnection(connection: PlaybackConnection) {
        Handler(Looper.getMainLooper()).post { connection.release() }
        shadowOf(Looper.getMainLooper()).idle()
    }

    /** Drives the real service's `onTaskRemoved` callback. */
    fun onTaskRemoved() {
        serviceController?.get()?.onTaskRemoved(null)
    }

    /** Whether the service stopped itself (`stopSelf`), Robolectric's observable. */
    fun isStoppedBySelf(): Boolean =
        serviceController?.get()?.let { shadowOf(it).isStoppedBySelf } ?: false

    fun pumpUntil(timeoutMs: Long = 10_000, condition: () -> Boolean): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < deadline) {
            // 10 ms steps, deliberately: coarser pumping (50 ms) loses a race
            // in GlobalKeyMapFlowTest's gate-restore on dispose about one run
            // in three. Sleeping 1 ms per step yields the CPU to Room/DataStore
            // background threads and keeps virtual playback time from racing
            // thousands of times faster than wall-clock time under parallel load.
            shadowOf(playbackThread.looper).idleFor(10, TimeUnit.MILLISECONDS)
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(1)
        }
        return condition()
    }

    fun settle(durationMs: Long = 1_000) {
        var remainingMs = durationMs
        while (remainingMs > 0) {
            shadowOf(playbackThread.looper).idleFor(50, TimeUnit.MILLISECONDS)
            shadowOf(Looper.getMainLooper()).idle()
            remainingMs -= 50
        }
    }
}
