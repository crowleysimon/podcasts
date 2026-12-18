package com.crowleysimon.podcasts.ui.screens.downloads

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import com.crowleysimon.podcasts.testing.testSettingsStore
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownloadsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var scope: CoroutineScope
    private val viewModels = mutableListOf<DownloadsViewModel>()
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var downloads: DownloadRepository
    private lateinit var settings: SettingsStore
    private lateinit var context: Context

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class FakeScheduler : DownloadScheduler {
        val enqueued = mutableListOf<String>()
        val expeditedFlags = mutableListOf<Boolean>()
        override fun enqueue(episodeId: String, expedited: Boolean) {
            enqueued += episodeId
            expeditedFlags += expedited
        }

        override fun cancel(episodeId: String) = Unit
    }

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
        downloads = DownloadRepository(database.podcastDao(), clock, context)
        settings = testSettingsStore(context, scope)
    }

    @After
    fun tearDown() {
        runBlocking {
            viewModels.forEach { viewModel ->
                viewModel.viewModelScope.cancel()
                withTimeoutOrNull(2_000) {
                    viewModel.viewModelScope.coroutineContext[Job]?.join()
                }
            }
        }
        database.close()
        scope.cancel()
    }

    private fun viewModel(scheduler: DownloadScheduler = FakeScheduler()): DownloadsViewModel =
        DownloadsViewModel(
            downloads = downloads,
            storage = StorageManager(downloads, context),
            enqueuer = DownloadEnqueuer(downloads, scheduler),
            settings = settings,
            clock = clock,
        ).also { viewModels += it }

    private suspend fun awaitDownloadState(id: String, state: String) {
        withContext(Dispatchers.IO) {
            withTimeout(5_000) {
                while (downloads.getEpisode(id)!!.downloadState != state) {
                    delay(20)
                }
            }
        }
    }

    private suspend fun seedEpisode(id: String) {
        val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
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

    @Test
    fun `failed downloads are listed and retry enqueues them`() = runTest {
        seedEpisode("e1")
        downloads.markFailed("e1", "HTTP 500")
        val scheduler = FakeScheduler()
        val vm = viewModel(scheduler)

        val items = vm.items.value
        assertTrue(items.any { it is DownloadItem.Failed && it.item.episode.id == "e1" })

        vm.retry("e1")
        assertEquals(listOf("e1"), scheduler.enqueued)
    }

    @Test
    fun `retry all enqueues every failure`() = runTest {
        seedEpisode("e1")
        seedEpisode("e2")
        downloads.markFailed("e1", "HTTP 500")
        downloads.markFailed("e2", "HTTP 404")
        val scheduler = FakeScheduler()
        val vm = viewModel(scheduler)

        vm.retryAll()

        assertEquals(setOf("e1", "e2"), scheduler.enqueued.toSet())
    }

    @Test
    fun retryAllEnqueuesFailuresAsExpedited() = runTest {
        seedEpisode("e1")
        downloads.markFailed("e1", "HTTP 500")
        val scheduler = FakeScheduler()
        val vm = viewModel(scheduler)

        vm.retryAll()

        assertEquals(listOf("e1"), scheduler.enqueued)
        assertEquals(listOf(true), scheduler.expeditedFlags)
    }

    @Test
    fun `delete resets the download`() = runTest {
        seedEpisode("e1")
        val file = File(context.filesDir, "downloads/pod/e1.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(10))
        }
        downloads.markDownloaded("e1", file.absolutePath, 10)
        val vm = viewModel()

        vm.delete("e1")

        assertEquals(DownloadState.NONE.name, downloads.getEpisode("e1")!!.downloadState)
    }

    @Test
    fun `storage summary reflects the cap`() = runBlocking {
        seedEpisode("e1")
        val file = File(context.filesDir, "downloads/pod/e1.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(2048))
        }
        downloads.markDownloaded("e1", file.absolutePath, 2048)
        val vm = viewModel()
        val summary = withContext(Dispatchers.IO) {
            withTimeout(5_000) { vm.storageSummary.first { it != "Storage" } }
        }

        assertEquals("Storage: 2.0 KB of 2.0 GB", summary)
    }

    @Test
    fun `delete all removes every downloaded file`() = runBlocking {
        seedEpisode("e1")
        seedEpisode("e2")
        val one = File(context.filesDir, "downloads/pod/e1.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(10))
        }
        val two = File(context.filesDir, "downloads/pod/e2.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(10))
        }
        downloads.markDownloaded("e1", one.absolutePath, 10)
        downloads.markDownloaded("e2", two.absolutePath, 10)
        val vm = viewModel()

        vm.deleteAll()

        withTimeout(15_000) {
            assertEquals("All downloads deleted", vm.status.first { it != null })
        }
        assertEquals(DownloadState.NONE.name, downloads.getEpisode("e1")!!.downloadState)
        assertEquals(DownloadState.NONE.name, downloads.getEpisode("e2")!!.downloadState)
        assertFalse(one.exists())
        assertFalse(two.exists())
    }

    @Test
    fun `auto cleanup toggle persists`() = runBlocking {
        assertTrue(settings.autoCleanupPlayed.first())
        val vm = viewModel()

        vm.toggleAutoCleanup(false)

        withContext(Dispatchers.IO) {
            withTimeout(15_000) {
                assertEquals(false, settings.autoCleanupPlayed.first { !it })
            }
        }
    }

    @Test
    fun `opening the screen enforces the storage cap`() = runBlocking {
        seedEpisode("played")
        seedEpisode("unplayed")
        val playedFile = File(context.filesDir, "downloads/pod/played.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(600))
        }
        val unplayedFile = File(context.filesDir, "downloads/pod/unplayed.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(600))
        }
        downloads.markDownloaded("played", playedFile.absolutePath, 600)
        downloads.markDownloaded("unplayed", unplayedFile.absolutePath, 600)
        episodes.setPlayed("played", true)
        settings.setStorageCapBytes(700)

        viewModel()
        awaitDownloadState("played", DownloadState.NONE.name)

        assertEquals(DownloadState.NONE.name, downloads.getEpisode("played")!!.downloadState)
        assertFalse(playedFile.exists())
        assertEquals(DownloadState.DOWNLOADED.name, downloads.getEpisode("unplayed")!!.downloadState)
        assertTrue(unplayedFile.exists())
    }
}
