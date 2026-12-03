package com.crowleysimon.podcasts.ui.format

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class FormattersTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `relative time steps through minutes, hours, days and weeks`() {
        val now = 10_000_000L
        assertEquals("now", Formatters.relativeTime(context, now - 30_000, now))
        assertEquals("5m", Formatters.relativeTime(context, now - 5 * 60_000, now))
        assertEquals("3h", Formatters.relativeTime(context, now - 3 * 60 * 60_000, now))
        assertEquals("2d", Formatters.relativeTime(context, now - 2 * 24 * 60 * 60_000, now))
        assertEquals("1w", Formatters.relativeTime(context, now - 8 * 24 * 60 * 60_000, now))
    }

    @Test
    fun `relative time ago renders just now when the label rounds to now`() {
        val now = 10_000_000L
        assertEquals("just now", Formatters.relativeTimeAgo(context, now - 30_000, now))
        assertEquals("5m ago", Formatters.relativeTimeAgo(context, now - 5 * 60_000, now))
    }

    @Test
    fun `duration formats hours and minutes`() {
        assertEquals("1:02:03", Formatters.duration(3723))
        assertEquals("12:34", Formatters.duration(754))
        assertEquals("", Formatters.duration(null))
        assertEquals("", Formatters.duration(0))
    }

    @Test
    fun `bytes scale to KB, MB and GB`() {
        assertEquals("512 B", Formatters.bytes(512))
        assertEquals("1.0 KB", Formatters.bytes(1024))
        assertEquals("1.5 MB", Formatters.bytes((1.5 * 1024 * 1024).toLong()))
        assertEquals("2.0 GB", Formatters.bytes(2L * 1024 * 1024 * 1024))
    }

    @Test
    fun `countdown formats minutes and seconds`() {
        assertEquals("14:32", Formatters.countdown(872_000))
        assertEquals("0:05", Formatters.countdown(5_000))
    }

    @Test
    fun `remaining floors to minutes and rolls to hours`() {
        assertEquals("<1m", Formatters.remaining(-1))
        assertEquals("<1m", Formatters.remaining(0))
        assertEquals("<1m", Formatters.remaining(59))
        assertEquals("1m", Formatters.remaining(60))
        assertEquals("18m", Formatters.remaining(18 * 60L))
        assertEquals("59m", Formatters.remaining(59 * 60L + 59))
        assertEquals("1h", Formatters.remaining(3600))
        assertEquals("1h 2m", Formatters.remaining(3600L + 2 * 60 + 5))
        assertEquals("1h 30m", Formatters.remaining(5400))
    }

    @Test
    fun `stat duration uses two units maximum`() {
        assertEquals("0 s", Formatters.statDuration(0))
        assertEquals("59 s", Formatters.statDuration(59_000))
        assertEquals("1 min", Formatters.statDuration(60_000))
        assertEquals("59 min", Formatters.statDuration(59 * 60_000L))
        assertEquals("1 h", Formatters.statDuration(60 * 60_000L))
        assertEquals("5 h 12 m", Formatters.statDuration((5 * 60 + 12) * 60_000L))
        assertEquals("1 d", Formatters.statDuration(24 * 60 * 60_000L))
        assertEquals("2 d 4 h", Formatters.statDuration((2 * 24 + 4) * 60 * 60_000L))
    }
}
