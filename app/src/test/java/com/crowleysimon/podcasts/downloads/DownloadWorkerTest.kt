package com.crowleysimon.podcasts.downloads

import android.app.Notification
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ForegroundInfo
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.crowleysimon.podcasts.network.NetworkStatus
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.RecordingLog
import com.crowleysimon.podcasts.testing.testSettingsStore
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownloadWorkerTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var downloads: DownloadRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var context: Context
    private lateinit var storage: StorageManager
    private lateinit var settings: SettingsStore
    private val settingsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val downloader = FakeDownloader()

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class FakeDownloader : Downloader {
        var result: DownloadResult = DownloadResult.Failure("not configured", retryable = false)
        var calls = 0
        var beforeProgress: suspend () -> Unit = {}
        var progress: List<Pair<Long, Long?>> = emptyList()

        override suspend fun download(
            episode: EpisodeEntity,
            onProgress: suspend (downloaded: Long, total: Long?) -> Unit,
        ): DownloadResult {
            calls++
            beforeProgress()
            progress.forEach { (downloaded, total) -> onProgress(downloaded, total) }
            return result
        }
    }

    private class RecordingNotifier : DownloadNotifier {
        val activeCounts = mutableListOf<Int>()

        override fun notification(activeCount: Int): Notification {
            activeCounts += activeCount
            return Notification()
        }

        override fun foregroundInfo(activeCount: Int): ForegroundInfo {
            activeCounts += activeCount
            return ForegroundInfo(1, Notification())
        }
    }

    private class FakeNetwork(var unmetered: Boolean = true) : NetworkStatus {
        override fun isUnmetered(): Boolean = unmetered
    }

    private class TestWorkerFactory(
        private val downloads: DownloadRepository,
        private val episodes: EpisodeRepository,
        private val downloader: Downloader,
        private val gate: DownloadGate,
        private val notifier: DownloadNotifier,
        private val storage: StorageManager,
        private val settings: SettingsStore,
        private val network: NetworkStatus,
        private val log: DiagnosticLog = DiagnosticLog.NoOp,
    ) : WorkerFactory() {
        override fun createWorker(
            appContext: Context,
            workerClassName: String,
            workerParameters: WorkerParameters,
        ): ListenableWorker? {
            if (workerClassName != DownloadWorker::class.java.name) return null
            return DownloadWorker(
                appContext,
                workerParameters,
                downloads,
                episodes,
                downloader,
                gate,
                notifier,
                storage,
                settings,
                network,
                log,
            )
        }
    }

    private val notifier = object : DownloadNotifier {
        override fun notification(activeCount: Int): Notification = error("not used")

        override fun foregroundInfo(activeCount: Int): ForegroundInfo = error("not used")
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        downloads = DownloadRepository(database.podcastDao(), clock, context)
        episodes = EpisodeRepository(database.podcastDao(), clock)
        storage = StorageManager(downloads, context)
        settings = testSettingsStore(context, settingsScope)
    }

    @After
    fun tearDown() {
        settingsScope.cancel()
        database.close()
    }

    private suspend fun seedEpisode(id: String) {
        val podcasts = PodcastRepository(database.podcastDao(), clock)
        val podcastId = podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = id,
                    podcastId = podcastId,
                    guid = id,
                    title = id,
                    descriptionHtml = null,
                    link = null,
                    audioUrl = "https://example.com/$id.mp3",
                    audioLengthBytes = null,
                    audioMimeType = null,
                    durationSeconds = null,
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
                    downloadState = DownloadState.NONE.name,
                    downloadPath = null,
                    downloadedBytes = 0,
                    downloadTotalBytes = null,
                    downloadError = null,
                    firstSeenAt = 1_000,
                    updatedAt = 1_000,
                ),
            ),
        )
    }

    private fun worker(
        attempt: Int,
        network: NetworkStatus = FakeNetwork(),
        foreground: Boolean = false,
        downloadNotifier: DownloadNotifier = notifier,
        log: DiagnosticLog = DiagnosticLog.NoOp,
    ): DownloadWorker =
        TestListenableWorkerBuilder.from(context, DownloadWorker::class.java)
            .setInputData(
                workDataOf(
                    DownloadWorker.KEY_EPISODE_ID to "e1",
                    DownloadWorker.KEY_FOREGROUND to foreground,
                ),
            )
            .setRunAttemptCount(attempt)
            .setWorkerFactory(
                TestWorkerFactory(
                    downloads,
                    episodes,
                    downloader,
                    DownloadGate(),
                    downloadNotifier,
                    storage,
                    settings,
                    network,
                    log,
                ),
            )
            .build()

    private suspend fun seedPlayedDownload(id: String, bytes: Long): String {
        seedEpisode(id)
        val file = File(context.filesDir, "downloads/pod/$id.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(bytes.toInt()))
        }
        downloads.markDownloaded(id, file.absolutePath, bytes)
        episodes.setPlayed(id, true)
        return file.absolutePath
    }

    @Test
    fun `a failed download is logged with episode and cause`() = runTest {
        seedEpisode("e1")
        downloader.result = DownloadResult.Failure("HTTP 404", retryable = false)
        val log = RecordingLog()

        val result = worker(attempt = 1, log = log).doWork()

        assertEquals(ListenableWorker.Result.failure(), result)
        val text = log.read()
        assertTrue("episode missing from:\n$text", text.contains("e1"))
        assertTrue("cause missing from:\n$text", text.contains("HTTP 404"))
    }

    @Test
    fun `a completed download enforces the storage cap`() = runTest {
        val playedPath = seedPlayedDownload("played", bytes = 600)
        seedEpisode("e1")
        settings.setStorageCapBytes(700)
        val downloaded = File(context.filesDir, "downloads/pod/e1.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(600))
        }
        downloader.result = DownloadResult.Success(downloaded.absolutePath, 600)

        val result = worker(attempt = 1).doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(DownloadState.NONE.name, downloads.getEpisode("played")!!.downloadState)
        assertFalse(File(playedPath).exists())
        assertEquals(DownloadState.DOWNLOADED.name, downloads.getEpisode("e1")!!.downloadState)
        assertTrue(downloaded.exists())
    }

    @Test
    fun `a retryable failure is queued during backoff`() = runTest {
        seedEpisode("e1")
        downloader.result = DownloadResult.Failure("HTTP 500", retryable = true)

        val result = worker(attempt = 1).doWork()

        assertEquals(ListenableWorker.Result.retry(), result)
        assertEquals(DownloadState.QUEUED.name, downloads.getEpisode("e1")!!.downloadState)
    }

    @Test
    fun `retryable failures stay queued until the final attempt`() = runTest {
        seedEpisode("e1")
        downloader.result = DownloadResult.Failure("HTTP 500", retryable = true)

        for (attempt in 0 until DownloadWorker.MAX_ATTEMPTS) {
            assertEquals(ListenableWorker.Result.retry(), worker(attempt).doWork())
            assertEquals(DownloadState.QUEUED.name, downloads.getEpisode("e1")!!.downloadState)
        }

        assertEquals(ListenableWorker.Result.failure(), worker(DownloadWorker.MAX_ATTEMPTS).doWork())
        assertEquals(DownloadState.FAILED.name, downloads.getEpisode("e1")!!.downloadState)
    }

    @Test
    fun `the final retryable failure is marked failed`() = runTest {
        seedEpisode("e1")
        downloader.result = DownloadResult.Failure("HTTP 500", retryable = true)

        repeat(DownloadWorker.MAX_ATTEMPTS) { attempt -> worker(attempt).doWork() }
        val result = worker(attempt = DownloadWorker.MAX_ATTEMPTS).doWork()

        assertEquals(ListenableWorker.Result.failure(), result)
        val episode = downloads.getEpisode("e1")!!
        assertEquals(DownloadState.FAILED.name, episode.downloadState)
        assertEquals("HTTP 500", episode.downloadError)
    }

    @Test
    fun `wifi deferrals do not consume the retryable error budget`() = runTest {
        seedEpisode("e1")
        settings.setWifiOnly(true)
        downloader.result = DownloadResult.Failure("HTTP 500", retryable = true)

        var attempt = 0
        repeat(DownloadWorker.MAX_ATTEMPTS) {
            assertEquals(
                ListenableWorker.Result.retry(),
                worker(attempt++, network = FakeNetwork(unmetered = false)).doWork(),
            )
        }
        repeat(DownloadWorker.MAX_ATTEMPTS) {
            assertEquals(
                ListenableWorker.Result.retry(),
                worker(attempt++, network = FakeNetwork(unmetered = true)).doWork(),
            )
        }

        assertEquals(
            ListenableWorker.Result.failure(),
            worker(attempt, network = FakeNetwork(unmetered = true)).doWork(),
        )
        assertEquals(DownloadState.FAILED.name, downloads.getEpisode("e1")!!.downloadState)
    }

    @Test
    fun `a non-retryable failure is marked failed`() = runTest {
        seedEpisode("e1")
        downloader.result = DownloadResult.Failure("HTTP 404", retryable = false)

        val result = worker(attempt = 1).doWork()

        assertEquals(ListenableWorker.Result.failure(), result)
        assertEquals(DownloadState.FAILED.name, downloads.getEpisode("e1")!!.downloadState)
    }

    @Test
    fun `wifi only defers a queued download on a metered network`() = runTest {
        seedEpisode("e1")
        settings.setWifiOnly(true)
        downloader.result = DownloadResult.Success("/tmp/e1.mp3", 10)

        val result = worker(attempt = 0, network = FakeNetwork(unmetered = false)).doWork()

        assertEquals(ListenableWorker.Result.retry(), result)
        assertEquals(DownloadState.QUEUED.name, downloads.getEpisode("e1")!!.downloadState)
        assertEquals(0, downloader.calls)
    }

    @Test
    fun `wifi only allows a queued download on an unmetered network`() = runTest {
        seedEpisode("e1")
        settings.setWifiOnly(true)
        val downloaded = File(context.filesDir, "downloads/pod/e1.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(10))
        }
        downloader.result = DownloadResult.Success(downloaded.absolutePath, 10)

        val result = worker(attempt = 0, network = FakeNetwork(unmetered = true)).doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(1, downloader.calls)
        assertEquals(DownloadState.DOWNLOADED.name, downloads.getEpisode("e1")!!.downloadState)
    }

    @Test
    fun `metered downloads proceed when wifi only is off`() = runTest {
        seedEpisode("e1")
        settings.setWifiOnly(false)
        val downloaded = File(context.filesDir, "downloads/pod/e1.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(10))
        }
        downloader.result = DownloadResult.Success(downloaded.absolutePath, 10)

        val result = worker(attempt = 0, network = FakeNetwork(unmetered = false)).doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(1, downloader.calls)
    }

    @Test
    fun `the foreground notification count follows the active downloads`() = runTest {
        seedEpisode("e1")
        seedEpisode("e2")
        downloads.markDownloading("e2")
        val downloaded = File(context.filesDir, "downloads/pod/e1.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(10))
        }
        downloader.result = DownloadResult.Success(downloaded.absolutePath, 10)
        downloader.beforeProgress = { downloads.markDownloaded("e2", "/tmp/e2.mp3", 10) }
        downloader.progress = listOf(10L to 10L)
        val recording = RecordingNotifier()

        val result = worker(attempt = 0, foreground = true, downloadNotifier = recording).doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(listOf(2, 1), recording.activeCounts)
    }

    @Test
    fun `the foreground notification count drops when a download completes`() = runTest {
        seedEpisode("e1")
        seedEpisode("e2")
        downloads.markDownloading("e1")
        downloads.markDownloading("e2")
        val downloaded = File(context.filesDir, "downloads/pod/e1.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(10))
        }
        downloader.result = DownloadResult.Success(downloaded.absolutePath, 10)
        val recording = RecordingNotifier()

        val result = worker(attempt = 0, foreground = true, downloadNotifier = recording).doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(listOf(2, 1), recording.activeCounts)
    }

    @Test
    fun `the stored byte count comes from the completed file`() = runTest {
        seedEpisode("e1")
        val downloaded = File(context.filesDir, "downloads/pod/e1.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(600))
        }
        downloader.result = DownloadResult.Success(downloaded.absolutePath, bytes = 999)

        val result = worker(attempt = 1).doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(600L, downloads.getEpisode("e1")!!.downloadedBytes)
    }

    @Test
    fun `cap eviction uses the real file size not the reported one`() = runTest {
        val playedPath = seedPlayedDownload("played", bytes = 600)
        seedEpisode("e1")
        settings.setStorageCapBytes(700)
        val downloaded = File(context.filesDir, "downloads/pod/e1.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(600))
        }
        downloader.result = DownloadResult.Success(downloaded.absolutePath, bytes = 10)

        val result = worker(attempt = 1).doWork()

        assertEquals(ListenableWorker.Result.success(), result)
        assertEquals(600L, downloads.getEpisode("e1")!!.downloadedBytes)
        assertEquals(DownloadState.NONE.name, downloads.getEpisode("played")!!.downloadState)
        assertFalse(File(playedPath).exists())
    }
}
