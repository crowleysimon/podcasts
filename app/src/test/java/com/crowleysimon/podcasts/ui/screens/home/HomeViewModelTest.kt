package com.crowleysimon.podcasts.ui.screens.home

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.media3.session.MediaController
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import com.crowleysimon.podcasts.work.RefreshCoordinator
import com.crowleysimon.podcasts.work.RefreshScheduler
import com.crowleysimon.podcasts.work.RefreshSummary
import com.crowleysimon.podcasts.work.Refresher
import com.crowleysimon.podcasts.testing.testSettingsStore
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class HomeViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var queue: QueueRepository
    private lateinit var settings: SettingsStore

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class FakeRefresher : Refresher {
        var calls = 0
        override suspend fun refreshAll(): RefreshSummary {
            calls++
            return RefreshSummary(newEpisodes = 4, failedPodcasts = 0)
        }

        override suspend fun refreshFeed(podcastId: String): RefreshSummary = RefreshSummary(0, 0)
    }

    private class FakeScheduler : RefreshScheduler {
        override fun schedulePeriodic() = Unit
        override fun refreshNow() = Unit
    }

    private class FakeConnection(
        context: Context,
        scope: CoroutineScope,
        initial: PlayerState,
    ) : PlaybackConnection(context, scope) {
        private val fake = MutableStateFlow(initial)
        override val state: StateFlow<PlayerState> = fake
        override suspend fun <T> withController(block: suspend (MediaController) -> T): T? = null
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
        settings = testSettingsStore(context, scope)
    }

    private val viewModels = mutableListOf<HomeViewModel>()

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
        connection: PlaybackConnection = FakeConnection(
            ApplicationProvider.getApplicationContext(),
            scope,
            PlayerState.Empty,
        ),
    ): HomeViewModel = HomeViewModel(
        podcasts = podcasts,
        episodes = episodes,
        refreshJobs = RefreshCoordinator(
            refresher = FakeRefresher(),
            scheduler = FakeScheduler(),
            podcasts = podcasts,
            settings = settings,
            clock = clock,
            scope = scope,
        ),
        connection = connection,
        coordinator = PlaybackCoordinator(connection, queue, episodes, settings),
        clock = clock,
    ).also { viewModels += it }

    private suspend fun seedPodcast(lastFetchedAt: Long?, lastResult: String = "ok") {
        database.podcastDao().upsertPodcast(
            PodcastEntity(
                id = "podcast",
                title = "Show",
                author = null,
                descriptionHtml = null,
                imageUrl = null,
                feedUrl = "https://example.com/podcast",
                siteUrl = null,
                lastFetchedAt = lastFetchedAt,
                lastResult = lastResult,
                etag = null,
                lastModified = null,
                errorMessage = null,
                createdAt = 1_000,
                updatedAt = 1_000,
            ),
        )
    }

    private suspend fun seedEpisode(
        id: String,
        positionMs: Long = 0,
        lastPlayedAt: Long? = null,
        played: Boolean = false,
    ) {
        val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = id,
                    podcastId = podcastId,
                    guid = id,
                    title = "Episode $id",
                    descriptionHtml = null,
                    link = null,
                    audioUrl = "https://example.com/$id.mp3",
                    audioLengthBytes = null,
                    audioMimeType = null,
                    durationSeconds = 1_800,
                    publishedAt = 1_000,
                    imageUrl = null,
                    seasonNumber = null,
                    episodeNumber = null,
                    chaptersUrl = null,
                    played = played,
                    playedAt = null,
                    playbackPositionMs = positionMs,
                    lastPlayedAt = lastPlayedAt,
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
    fun `empty library has no rows`() = runTest {
        val vm = viewModel()
        assertEquals(HomeContent(), vm.content.first())
    }

    @Test
    fun `in progress and new releases lists are built`() = runTest {
        seedEpisode("e1", positionMs = 120_000, lastPlayedAt = 5_000)

        val content = viewModel().content.first()

        assertTrue(content.inProgress.any { it.episode.id == "e1" })
        assertTrue(content.newReleases.any { it.episode.id == "e1" })
    }

    @Test
    fun `played episodes are hidden from new releases`() = runTest {
        seedEpisode("unplayed", positionMs = 0)
        seedEpisode("played", positionMs = 0, played = true)

        val content = viewModel().content.first()

        assertTrue(content.newReleases.any { it.episode.id == "unplayed" })
        assertFalse(content.newReleases.any { it.episode.id == "played" })
    }

    @Test
    fun `new releases shows more than ten episodes and caps each show at ten`() = runTest {
        val showA = podcasts.addPodcast("Show A", "https://a.example/feed", null, null, null, null)
        val showB = podcasts.addPodcast("Show B", "https://b.example/feed", null, null, null, null)
        for (i in 1..12) {
            seedEpisodeOn(showA, "a$i", 100L + i)
        }
        for (i in 1..5) {
            seedEpisodeOn(showB, "b$i", 200L + i)
        }

        val content = viewModel().content.first()

        assertEquals(15, content.newReleases.size)
        assertEquals("b5", content.newReleases.first().episode.id)
        assertFalse(content.newReleases.any { it.episode.id == "a1" || it.episode.id == "a2" })
    }

    private suspend fun seedEpisodeOn(podcastId: String, id: String, publishedAt: Long) {
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = id,
                    podcastId = podcastId,
                    guid = id,
                    title = "Episode $id",
                    descriptionHtml = null,
                    link = null,
                    audioUrl = "https://example.com/$id.mp3",
                    audioLengthBytes = null,
                    audioMimeType = null,
                    durationSeconds = 1_800,
                    publishedAt = publishedAt,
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
                    firstSeenAt = publishedAt,
                    updatedAt = publishedAt,
                ),
            ),
        )
    }

    @Test
    fun `completing an episode removes it from new releases`() = runTest {
        seedEpisode("e1", positionMs = 0)
        val vm = viewModel()

        assertTrue(vm.content.first().newReleases.any { it.episode.id == "e1" })

        episodes.setPlayed("e1", true)

        val updated = vm.content.first { content ->
            content.newReleases.none { it.episode.id == "e1" }
        }
        assertFalse(updated.newReleases.any { it.episode.id == "e1" })
    }

    @Test
    fun `content loads at construction without waiting for a subscriber`() = runTest {
        seedEpisode("e1", positionMs = 0)

        val vm = viewModel()
        advanceUntilIdle()

        assertTrue(vm.loaded.value)
        assertTrue(vm.content.value.newReleases.any { it.episode.id == "e1" })
    }

    @Test
    fun `the currently playing episode stays on home`() = runTest {
        seedEpisode("e1", positionMs = 5_000, lastPlayedAt = 5_000)
        val connection = FakeConnection(
            ApplicationProvider.getApplicationContext(),
            scope,
            PlayerState(currentEpisodeId = "e1", isPlaying = true, queueIndex = 0),
        )

        val content = viewModel(connection).content.first()

        assertEquals("e1", content.inProgress.first().episode.id)
        assertTrue(content.newReleases.any { it.episode.id == "e1" })
    }

    @Test
    fun `a failed refresh raises the banner`() = runTest {
        seedPodcast(lastFetchedAt = 1_000, lastResult = "error")

        val content = viewModel().content.first()

        assertTrue(content.refreshFailed)
    }

    @Test
    fun `refresh updates the summary state`() = runTest {
        val refresher = FakeRefresher()
        val connection = FakeConnection(
            ApplicationProvider.getApplicationContext(),
            scope,
            PlayerState.Empty,
        )
        val vm = HomeViewModel(
            podcasts = podcasts,
            episodes = episodes,
            refreshJobs = RefreshCoordinator(
                refresher = refresher,
                scheduler = FakeScheduler(),
                podcasts = podcasts,
                settings = settings,
                clock = clock,
                scope = scope,
            ),
            connection = connection,
            coordinator = PlaybackCoordinator(connection, queue, episodes, settings),
            clock = clock,
        ).also { viewModels += it }

        vm.refreshNow()

        // RefreshCoordinator deliberately executes on the injected application scope.
        // Wait for its StateFlow instead of racing this test's Dispatchers.IO worker.
        val state = withTimeout(5_000) {
            vm.refreshState.filterIsInstance<RefreshUiState.Done>().first()
        }
        assertEquals(1, refresher.calls)
        assertEquals(RefreshUiState.Done(RefreshSummary(4, 0)), state)
    }

    @Test
    fun `a fetch that rounds to now reports the structured value`() = runTest {
        seedPodcast(lastFetchedAt = clock.millis() - 30_000)
        val vm = viewModel()

        // The ViewModel emits data, not English: the wording is resolved in
        // HomeScreen, which is the only layer that can reach string resources.
        val subtitle = vm.subtitle.filterNotNull().first()
        assertTrue(subtitle is HomeViewModel.Subtitle.LastUpdated)
        assertEquals(clock.millis() - 30_000, (subtitle as HomeViewModel.Subtitle.LastUpdated).epochMillis)
    }

    @Test
    fun `an older fetch carries both timestamps so the UI can format it`() = runTest {
        seedPodcast(lastFetchedAt = clock.millis() - 5 * 60_000)
        val vm = viewModel()

        val subtitle = vm.subtitle.filterNotNull().first()
        assertTrue(subtitle is HomeViewModel.Subtitle.LastUpdated)
        val last = subtitle as HomeViewModel.Subtitle.LastUpdated
        assertEquals(clock.millis() - 5 * 60_000, last.epochMillis)
        assertEquals(clock.millis(), last.nowMillis)
    }

    @Test
    fun `the empty library is loaded without waiting for a subscriber`() = runTest {
        val vm = viewModel()
        advanceUntilIdle()

        assertTrue(vm.loaded.value)
        assertEquals(HomeContent(), vm.content.value)
    }
}
