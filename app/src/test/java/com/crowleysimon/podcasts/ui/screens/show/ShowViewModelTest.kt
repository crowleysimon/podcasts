package com.crowleysimon.podcasts.ui.screens.show

import androidx.lifecycle.viewModelScope
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeFilter
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import com.crowleysimon.podcasts.ui.screens.home.RefreshUiState
import com.crowleysimon.podcasts.work.RefreshSummary
import com.crowleysimon.podcasts.work.Refresher
import com.crowleysimon.podcasts.testing.testSettingsStore
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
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
class ShowViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var settings: SettingsStore

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class FakeRefresher : Refresher {
        val refreshed = mutableListOf<String>()
        override suspend fun refreshAll(): RefreshSummary = RefreshSummary(0, 0)
        override suspend fun refreshFeed(podcastId: String): RefreshSummary {
            refreshed += podcastId
            return RefreshSummary(2, 0)
        }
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
        settings = testSettingsStore(context, scope)
    }

    private val viewModels = mutableListOf<ShowViewModel>()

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

    private fun viewModel(refresher: Refresher = FakeRefresher()): ShowViewModel {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val connection = PlaybackConnection(context, scope)
        val downloadRepository = DownloadRepository(database.podcastDao(), clock, context)
        return ShowViewModel(
            podcasts = podcasts,
            episodes = episodes,
            refresher = refresher,
            coordinator = PlaybackCoordinator(connection, QueueRepository(database.podcastDao(), clock), episodes, settings),
            enqueuer = DownloadEnqueuer(downloadRepository, NoopDownloadScheduler()),
            storage = StorageManager(downloadRepository, context),
            clock = clock,
        ).also { viewModels += it }
    }

    private class NoopDownloadScheduler : DownloadScheduler {
        override fun enqueue(episodeId: String, expedited: Boolean) = Unit
        override fun cancel(episodeId: String) = Unit
    }

    private suspend fun seedShow(): String {
        val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = "e1",
                    podcastId = podcastId,
                    guid = "e1",
                    title = "One",
                    descriptionHtml = null,
                    link = null,
                    audioUrl = "https://example.com/1.mp3",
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
        return podcastId
    }

    @Test
    fun `filter cycles all unplayed downloaded`() = runTest {
        val vm = viewModel()
        assertEquals(EpisodeFilter.ALL, vm.filter.value)
        vm.cycleFilter()
        assertEquals(EpisodeFilter.UNPLAYED, vm.filter.value)
        vm.cycleFilter()
        assertEquals(EpisodeFilter.DOWNLOADED, vm.filter.value)
        vm.cycleFilter()
        assertEquals(EpisodeFilter.ALL, vm.filter.value)
    }

    @Test
    fun `refresh feeds the show and records the summary`() = runTest {
        val podcastId = seedShow()
        val refresher = FakeRefresher()
        val vm = viewModel(refresher)
        vm.observe(podcastId)

        vm.refreshNow()

        assertEquals(listOf(podcastId), refresher.refreshed)
        assertEquals(RefreshUiState.Done(RefreshSummary(2, 0)), vm.refreshState.value)
    }

    @Test
    fun `auto-download turns off when enabled and cycles counts when off`() = runTest {
        val podcastId = seedShow()
        val vm = viewModel()
        vm.observe(podcastId)

        vm.setAutoDownload(enabled = true, count = 5)
        vm.cycleAutoDownload()
        assertEquals(false, podcasts.getPodcast(podcastId)!!.autoDownload)
        assertEquals(5, podcasts.getPodcast(podcastId)!!.autoDownloadCount)

        vm.cycleAutoDownload()
        assertEquals(true, podcasts.getPodcast(podcastId)!!.autoDownload)
        assertEquals(10, podcasts.getPodcast(podcastId)!!.autoDownloadCount)

        vm.setAutoDownload(enabled = true, count = 10)
        vm.cycleAutoDownload()
        vm.cycleAutoDownload()
        assertEquals(true, podcasts.getPodcast(podcastId)!!.autoDownload)
        assertEquals(1, podcasts.getPodcast(podcastId)!!.autoDownloadCount)
    }

    @Test
    fun `show settings persist and unsubscribe hides the show`() = runTest {
        val podcastId = seedShow()
        val vm = viewModel()
        vm.observe(podcastId)

        vm.setAutoDownload(enabled = true, count = 5)
        vm.toggleNotify()
        assertEquals(true, podcasts.getPodcast(podcastId)!!.autoDownload)
        assertEquals(5, podcasts.getPodcast(podcastId)!!.autoDownloadCount)
        assertEquals(false, podcasts.getPodcast(podcastId)!!.notifyNewEpisodes)

        vm.unsubscribe {}
        assertNull(podcasts.observePodcast(podcastId).first())
    }

    @Test
    fun `skip intro cycles through the presets and wraps to off`() = runTest {
        val podcastId = seedShow()
        val vm = viewModel()
        vm.observe(podcastId)

        assertEquals(0L, podcasts.getPodcast(podcastId)!!.skipFirstMs)
        vm.cycleSkipFirst()
        assertEquals(15_000L, podcasts.getPodcast(podcastId)!!.skipFirstMs)
        repeat(ShowViewModel.SKIP_PRESETS.size - 1) { vm.cycleSkipFirst() }
        assertEquals(0L, podcasts.getPodcast(podcastId)!!.skipFirstMs)
    }

    @Test
    fun `skip outro cycles through the presets and wraps to off`() = runTest {
        val podcastId = seedShow()
        val vm = viewModel()
        vm.observe(podcastId)

        assertEquals(0L, podcasts.getPodcast(podcastId)!!.skipLastMs)
        vm.cycleSkipLast()
        assertEquals(15_000L, podcasts.getPodcast(podcastId)!!.skipLastMs)
        repeat(ShowViewModel.SKIP_PRESETS.size - 1) { vm.cycleSkipLast() }
        assertEquals(0L, podcasts.getPodcast(podcastId)!!.skipLastMs)
    }
}
