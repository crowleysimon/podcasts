package com.crowleysimon.podcasts.ui.screens.nowplaying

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
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.PlayerState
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
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NowPlayingViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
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

    private class FakeConnection(context: Context, scope: CoroutineScope) :
        PlaybackConnection(context, scope) {
        override val state: StateFlow<PlayerState> =
            MutableStateFlow(PlayerState(currentEpisodeId = "e1"))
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
        queue = QueueRepository(database.podcastDao(), clock)
        downloads = DownloadRepository(database.podcastDao(), clock, context)
        settings = testSettingsStore(context, scope)
    }

    private val viewModels = mutableListOf<NowPlayingViewModel>()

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

    private fun viewModel(scheduler: DownloadScheduler = FakeScheduler()): NowPlayingViewModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val connection = FakeConnection(context, scope)
        return NowPlayingViewModel(
            episodes = episodes,
            podcasts = podcasts,
            chapters = ChapterRepository(database.podcastDao(), clock),
            queue = queue,
            downloads = downloads,
            enqueuer = DownloadEnqueuer(downloads, scheduler),
            coordinator = PlaybackCoordinator(connection, queue, episodes, settings),
            connection = connection,
            settings = settings,
        ).also { viewModels += it }
    }

    private suspend fun seedEpisode(id: String = "e1") {
        val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = id,
                    podcastId = podcastId,
                    guid = id,
                    title = "One",
                    descriptionHtml = null,
                    link = null,
                    audioUrl = "https://example.com/$id.mp3",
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
    }

    @Test
    fun `speed override is written and cleared`() = runTest {
        seedEpisode()
        val vm = viewModel()

        vm.setSpeed(1.5f)
        assertEquals(1.5f, episodes.getEpisode("e1")!!.speedOverride)

        vm.resetSpeedToDefault()
        assertNull(episodes.getEpisode("e1")!!.speedOverride)
    }

    @Test
    fun `download action enqueues the episode`() = runTest {
        seedEpisode()
        val scheduler = FakeScheduler()
        val vm = viewModel(scheduler)

        vm.download("e1")

        assertEquals(listOf("e1"), scheduler.enqueued)
        assertEquals(DownloadState.QUEUED.name, episodes.getEpisode("e1")!!.downloadState)
    }

    @Test
    fun `mark played writes through the coordinator`() = runTest {
        seedEpisode()
        val vm = viewModel()

        vm.markPlayed("e1", true)

        assertEquals(true, episodes.getEpisode("e1")!!.played)
    }

    @Test
    fun upNextCountExcludesThePlayingEpisode() = runTest {
        seedEpisode("e1")
        seedEpisode("e2")
        listOf("e1", "e2").forEach { queue.enqueue(it) }
        val vm = viewModel()

        assertEquals(2, queue.queueEntries().size)
        assertEquals(1, vm.queueSize.first { it > 0 })
    }
}
