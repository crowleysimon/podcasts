package com.crowleysimon.podcasts.downloads

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.testing.RecordingLog
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OkHttpDownloaderTest {
    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private lateinit var server: MockWebServer
    private lateinit var downloader: OkHttpDownloader
    private lateinit var context: Context
    private lateinit var log: RecordingLog

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        server = MockWebServer()
        server.start()
        log = RecordingLog()
        downloader = OkHttpDownloader(OkHttpClient(), context, clock, log)
    }

    @After
    fun tearDown() {
        server.close()
    }

    private fun episode(url: String = server.url("/audio.mp3").toString()) = EpisodeEntity(
        id = "podcast-1_abc",
        podcastId = "podcast-1",
        guid = "g1",
        title = "One",
        descriptionHtml = null,
        link = null,
        audioUrl = url,
        audioLengthBytes = null,
        audioMimeType = "audio/mpeg",
        durationSeconds = 600,
        publishedAt = 1_000,
        imageUrl = null,
        seasonNumber = null,
        episodeNumber = null,
        chaptersUrl = null,
        played = false,
        playedAt = null,
        playbackPositionMs = 0,
        lastPlayedAt = null,
        speedOverride = null,
        downloadState = DownloadState.QUEUED.name,
        downloadPath = null,
        downloadedBytes = 0,
        downloadTotalBytes = null,
        downloadError = null,
        firstSeenAt = 1_000,
        updatedAt = 1_000,
    )

    private fun partFiles(): List<File> =
        File(context.filesDir, "downloads/podcast-1").listFiles()?.filter { it.name.endsWith(".part") } ?: emptyList()

    @Test
    fun `successful download streams, reports progress and renames`() = runTest {
        val bytes = ByteArray(2048) { 7 }
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "audio/mpeg")
                .body(okio.Buffer().write(bytes))
                .build(),
        )
        val progress = mutableListOf<Long>()

        val result = downloader.download(episode()) { downloaded, _ -> progress += downloaded }

        val success = result as DownloadResult.Success
        assertEquals(2048L, success.bytes)
        assertTrue(File(success.path).exists())
        assertTrue(progress.isNotEmpty())
        assertTrue(partFiles().isEmpty())
    }

    @Test
    fun `http 404 is not retryable and leaves no part file`() = runTest {
        server.enqueue(MockResponse.Builder().code(404).build())

        val result = downloader.download(episode()) { _, _ -> }

        val failure = result as DownloadResult.Failure
        assertEquals("HTTP 404", failure.message)
        assertFalse(failure.retryable)
        assertTrue(partFiles().isEmpty())
    }

    @Test
    fun `http 500 and 429 are retryable`() = runTest {
        server.enqueue(MockResponse.Builder().code(500).build())
        assertTrue((downloader.download(episode()) { _, _ -> } as DownloadResult.Failure).retryable)

        server.enqueue(MockResponse.Builder().code(429).build())
        assertTrue((downloader.download(episode()) { _, _ -> } as DownloadResult.Failure).retryable)
    }

    @Test
    fun `an html error page is rejected as not audio`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "text/html")
                .body("<html>oops</html>")
                .build(),
        )

        val failure = downloader.download(episode()) { _, _ -> } as DownloadResult.Failure
        assertEquals("Not an audio file", failure.message)
        assertFalse(failure.retryable)
        assertTrue(partFiles().isEmpty())
    }

    @Test
    fun `malformed url is reported as a failure`() = runTest {
        val result = downloader.download(episode("not a url")) { _, _ -> }

        val failure = result as DownloadResult.Failure
        assertTrue(failure.message.isNotBlank())
        assertTrue(partFiles().isEmpty())
    }

    @Test
    fun `download failures are logged with the url and status`() = runTest {
        val url = server.url("/missing.mp3").toString()
        server.enqueue(MockResponse.Builder().code(404).build())

        downloader.download(episode(url)) { _, _ -> }

        val text = log.read()
        assertTrue("url missing from:\n$text", text.contains(url))
        assertTrue("status missing from:\n$text", text.contains("HTTP 404"))
    }

    @Test
    fun `cancelling a stalled body closes it and removes the partial file`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .code(200)
                .addHeader("Content-Type", "audio/mpeg")
                .body(okio.Buffer().write(ByteArray(2)))
                .throttleBody(1, 5, java.util.concurrent.TimeUnit.SECONDS)
                .build(),
        )
        val download = launch(Dispatchers.IO) { downloader.download(episode()) { _, _ -> } }
        assertTrue(server.takeRequest(5, TimeUnit.SECONDS)?.requestLine?.contains("/audio.mp3") == true)
        withTimeout(5_000) {
            while (partFiles().isEmpty()) kotlinx.coroutines.delay(10)
        }

        download.cancelAndJoin()

        assertTrue(download.isCancelled)
        assertTrue(partFiles().isEmpty())
    }
}
