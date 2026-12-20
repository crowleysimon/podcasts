package com.crowleysimon.podcasts.playback

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.testing.RecordingLog
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class PlaybackConnectionTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `ticker refreshes state on the main looper`() {
        val connection = PlaybackConnection(context, CoroutineScope(Dispatchers.Default))
        try {
            var refreshes = 0
            var mainLooperRefreshes = 0

            connection.startTicker {
                refreshes++
                if (Looper.myLooper() == Looper.getMainLooper()) mainLooperRefreshes++
            }

            assertEquals(1, refreshes)
            assertEquals(1, mainLooperRefreshes)

            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)

            assertEquals(2, refreshes)
            assertEquals(2, mainLooperRefreshes)
        } finally {
            connection.release()
        }
    }

    @Test
    fun `a command sent before the controller connects is logged as dropped`() = runBlocking {
        val log = RecordingLog()
        val connection = PlaybackConnection(
            context,
            CoroutineScope(Dispatchers.Default),
            log,
        )
        try {
            val delivered = connection.sendCustomCommand("test-action")

            assertFalse(delivered)
            val text = log.read()
            assertTrue("dropped command not logged:\n$text", text.contains("test-action"))
            assertTrue("reason not logged:\n$text", text.contains("not connected"))
        } finally {
            connection.release()
        }
    }
}
