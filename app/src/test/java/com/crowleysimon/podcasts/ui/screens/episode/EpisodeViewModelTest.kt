package com.crowleysimon.podcasts.ui.screens.episode

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.ChapterRepository
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.ParsedChapter
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.reader.ArticleBlock
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import com.crowleysimon.podcasts.testing.testSettingsStore
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EpisodeViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var chapters: ChapterRepository
    private lateinit var queue: QueueRepository
    private lateinit var downloads: DownloadRepository
    private lateinit var settings: SettingsStore

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class FakeScheduler : DownloadScheduler {
        val enqueued = mutableListOf<String>()
        override fun enqueue(episodeId: String, expedited: Boolean) {
            enqueued += episodeId
        }

        override fun cancel(episodeId: String) = Unit
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
        chapters = ChapterRepository(database.podcastDao(), clock)
        queue = QueueRepository(database.podcastDao(), clock)
        downloads = DownloadRepository(database.podcastDao(), clock, context)
        settings = testSettingsStore(context, scope)
    }

    private val viewModels = mutableListOf<EpisodeViewModel>()

    @After
    fun tearDown() {
        runBlocking {
            viewModels.forEach { vm ->
                vm.viewModelScope.cancel()
                vm.viewModelScope.coroutineContext[Job]?.join()
            }
        }
        scope.cancel()
        database.close()
    }

    private fun viewModel(
        scheduler: DownloadScheduler = FakeScheduler(),
        store: SettingsStore = settings,
    ): EpisodeViewModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val connection = PlaybackConnection(context, scope)
        return EpisodeViewModel(
            episodes = episodes,
            podcasts = podcasts,
            chapters = chapters,
            queue = queue,
            downloads = downloads,
            enqueuer = DownloadEnqueuer(downloads, scheduler),
            coordinator = PlaybackCoordinator(connection, queue, episodes, store),
            connection = connection,
            storage = StorageManager(downloads, context),
            settings = store,
            clock = clock,
        ).also { viewModels += it }
    }

    private suspend fun seedEpisode(descriptionHtml: String? = "<p>Notes with <a href=\"https://example.com\">a link</a></p>"): String {
        val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = "e1",
                    podcastId = podcastId,
                    guid = "e1",
                    title = "One",
                    descriptionHtml = descriptionHtml,
                    link = "https://example.com/1",
                    audioUrl = "https://example.com/1.mp3",
                    audioLengthBytes = null,
                    audioMimeType = null,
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
        return podcastId
    }

    @Test
    fun `queue actions add play next and remove`() = runTest {
        seedEpisode()
        val vm = viewModel()
        vm.observe("e1")

        vm.addToQueue()
        assertTrue(queue.isQueued("e1"))

        vm.removeFromQueue()
        assertFalse(queue.isQueued("e1"))

        vm.playNext()
        assertTrue(queue.isQueued("e1"))
    }

    @Test
    fun `download action enqueues and delete resets`() = runTest {
        seedEpisode()
        val scheduler = FakeScheduler()
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = testSettingsStore(context, backgroundScope)
        val vm = viewModel(scheduler, store)
        vm.observe("e1")

        vm.download()
        advanceUntilIdle()
        assertEquals(listOf("e1"), scheduler.enqueued)
        assertEquals(DownloadState.QUEUED.name, episodes.getEpisode("e1")!!.downloadState)

        database.podcastDao().setDownloaded("e1", "/tmp/e1.mp3", 10, 1)
        vm.deleteDownload()
        advanceUntilIdle()
        assertEquals(DownloadState.NONE.name, episodes.getEpisode("e1")!!.downloadState)
    }

    @Test
    fun `mark played toggles and links are collected from the show notes`() = runTest {
        seedEpisode()
        val vm = viewModel()
        vm.observe("e1")

        vm.setPlayed(true)
        assertTrue(episodes.getEpisode("e1")!!.played)

        assertEquals("https://example.com", vm.links.first { it.isNotEmpty() }.single().url)
    }

    @Test
    fun `show notes strip scripts and event handlers from blocks and links`() = runTest {
        seedEpisode(
            descriptionHtml = "<p>Hello<script>alert('x')</script> " +
                "<span onclick=\"steal()\">world</span> " +
                "<a href=\"javascript:alert(1)\">bad</a> " +
                "<a href=\"https://good.example/page\">good</a></p>",
        )
        val vm = viewModel()
        vm.observe("e1")

        val html = vm.blocks.first { it.isNotEmpty() }
            .filterIsInstance<ArticleBlock.Paragraph>()
            .joinToString(" ") { it.html }
        assertTrue(html.contains("Hello"))
        assertFalse(html.contains("<script", ignoreCase = true))
        assertFalse(html.contains("onclick", ignoreCase = true))

        val links = vm.links.first { it.isNotEmpty() }
        assertEquals(listOf("https://good.example/page"), links.map { it.url })
    }

    @Test
    fun `download warning clears on the next action`() = runTest {
        seedEpisode()
        val downloaded = episodes.getEpisode("e1")!!.copy(
            id = "e2",
            guid = "e2",
            title = "Two",
            downloadState = DownloadState.DOWNLOADED.name,
            downloadPath = "/tmp/e2.mp3",
            downloadedBytes = 10,
        )
        database.podcastDao().upsertEpisodes(listOf(downloaded))
        settings.setStorageCapBytes(5)

        val vm = viewModel()
        vm.observe("e1")

        vm.download()
        assertNotNull(vm.warning.first { it != null })

        vm.deleteDownload()
        assertNull(vm.warning.value)
    }

    @Test
    fun `download warning is silent when only played downloads exceed the cap`() = runTest {
        seedEpisode()
        val played = episodes.getEpisode("e1")!!.copy(
            id = "e2",
            guid = "e2",
            title = "Two",
            played = true,
            playedAt = 1_000,
            downloadState = DownloadState.DOWNLOADED.name,
            downloadPath = "/tmp/e2.mp3",
            downloadedBytes = 10,
        )
        database.podcastDao().upsertEpisodes(listOf(played))
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = testSettingsStore(context, backgroundScope)
        store.setStorageCapBytes(5)
        val scheduler = FakeScheduler()

        val vm = viewModel(scheduler, store)
        vm.observe("e1")

        vm.download()
        advanceUntilIdle()

        assertEquals(listOf("e1"), scheduler.enqueued)
        assertNull(vm.warning.value)
    }

    @Test
    fun `chapters are observed from the repository`() = runTest {
        seedEpisode()
        chapters.replace("e1", listOf(ParsedChapter(0, "Intro", null)), "PODCASTING_2_0")
        val vm = viewModel()
        vm.observe("e1")

        assertEquals("Intro", vm.chapters.first().single().title)
    }
}
