package com.crowleysimon.podcasts.diagnostics

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class FileDiagnosticLogTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val clock = Clock.fixed(Instant.parse("2026-12-21T10:15:30.123Z"), ZoneId.of("UTC"))
    private lateinit var directory: File

    @Before
    fun setUp() {
        directory = File(context.filesDir, "diagnostics-test-${System.nanoTime()}")
        directory.deleteRecursively()
    }

    @After
    fun tearDown() {
        directory.deleteRecursively()
    }

    private fun newLog(maxBytes: Int = FileDiagnosticLog.DEFAULT_MAX_BYTES) =
        FileDiagnosticLog(context, clock, directory = directory, maxBytes = maxBytes)

    @Test
    fun `writes timestamped entries with level category and throwable stack`() {
        val log = newLog()

        log.info("playback", "Started episode e1")
        log.warn("refresh", "Broken show returned HTTP 500")
        log.error("crash", "Uncaught exception", IllegalStateException("bad state"))

        val text = log.read()
        assertTrue("timestamp missing from:\n$text", text.contains("2026-12-21T10:15:30.123Z"))
        assertTrue(text.contains("INFO [playback] Started episode e1"))
        assertTrue(text.contains("WARN [refresh] Broken show returned HTTP 500"))
        assertTrue(text.contains("ERROR [crash] Uncaught exception"))
        assertTrue("stack trace missing from:\n$text", text.contains("IllegalStateException: bad state"))
    }

    @Test
    fun `rotates old entries so the stored log stays bounded`() {
        val log = newLog(maxBytes = 200)
        repeat(8) { index ->
            log.info("test", "entry-$index ${"x".repeat(100)}")
        }

        val current = File(directory, "podcasts.log").length()
        val archive = File(directory, "podcasts.log.1").let { if (it.exists()) it.length() else 0L }
        assertTrue("current log grew past the cap: $current", current <= 200)
        assertTrue("archive grew past the cap: $archive", archive <= 200)
        val text = log.read()
        assertTrue("latest entry must survive rotation", text.contains("entry-7"))
        assertFalse("old entries must be dropped", text.contains("entry-0"))
    }

    @Test
    fun `sanitizes credentials signed requests redirects and content uris`() {
        val log = newLog()
        log.info(
            "http",
            "GET https://alice:secret@private.example/feed.xml?token=feed-secret#private " +
                "-> https://cdn.example/audio.mp3?X-Amz-Signature=signed-secret&x=1 " +
                "destination=content://com.android.providers.downloads/secret/42",
        )
        log.error(
            "http",
            "request failed",
            IOException("https://user:password@edge.example/redirect?signature=trace-secret"),
        )

        val stored = File(directory, "podcasts.log").readText()

        assertTrue(stored.contains("https://private.example/feed.xml"))
        assertTrue(stored.contains("https://cdn.example/audio.mp3"))
        assertFalse(stored.contains("alice"))
        assertFalse(stored.contains("secret"))
        assertFalse(stored.contains("password"))
        assertFalse(stored.contains("token="))
        assertFalse(stored.contains("X-Amz-Signature"))
        assertFalse(stored.contains("content://com.android"))
    }

    @Test
    fun `sanitizes malformed urls without throwing or leaking input`() {
        val log = newLog()

        log.warn("http", "bad=https://user:pw@private.example/%ZZ?signature=do-not-export")

        val text = log.read()
        assertTrue(text.contains("<redacted-url>"))
        assertFalse(text.contains("do-not-export"))
        assertFalse(text.contains("user:pw"))
    }

    @Test
    fun `read also redacts legacy unredacted files`() {
        directory.mkdirs()
        File(directory, "podcasts.log").writeText(
            "2026-01-01 INFO [http] https://u:p@old.example/feed?token=legacy-secret\n",
        )

        val text = newLog().read()

        assertTrue(text.contains("https://old.example/feed"))
        assertFalse(text.contains("legacy-secret"))
        assertFalse(text.contains("u:p"))
    }

    @Test
    fun `no-op log discards entries and reads empty`() {
        DiagnosticLog.NoOp.info("test", "ignored")
        DiagnosticLog.NoOp.error("test", "ignored", RuntimeException("ignored"))
        assertTrue(DiagnosticLog.NoOp.read().isEmpty())
    }
}
