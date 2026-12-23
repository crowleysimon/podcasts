package com.crowleysimon.podcasts.ui.components

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.screens.home.HomeScreen
import com.crowleysimon.podcasts.ui.screens.home.HomeViewModel
import com.crowleysimon.podcasts.ui.screens.subscriptions.SubscriptionsScreen
import com.crowleysimon.podcasts.ui.screens.subscriptions.SubscriptionsViewModel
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MiniPlayerPlacementTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var settings: SettingsStore
    private lateinit var navigator: Navigator
    private lateinit var controller: AppController

    private val clock = Clock.fixed(Instant.parse("2026-09-14T10:00:00Z"), ZoneId.of("UTC"))

    private class FakeRefresher : Refresher {
        override suspend fun refreshAll(): RefreshSummary = RefreshSummary(0, 0)
        override suspend fun refreshFeed(podcastId: String): RefreshSummary = RefreshSummary(0, 0)
    }

    private class NoopRefreshScheduler : RefreshScheduler {
        override fun schedulePeriodic() = Unit
        override fun refreshNow() = Unit
    }

    private class FakeConnection(
        context: Context,
        scope: CoroutineScope,
    ) : PlaybackConnection(context, scope) {
        override val state: StateFlow<PlayerState> = MutableStateFlow(
            PlayerState(
                currentEpisodeId = EPISODE_ID,
                isPlaying = true,
                durationMs = 600_000,
                positionMs = 0,
            ),
        )
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
        settings = testSettingsStore(context, scope)
        navigator = Navigator()
        controller = AppController(navigator)
        runBlocking { seedShow() }
    }

    @After
    fun tearDown() {
        scope.cancel()
        database.close()
    }

    private suspend fun seedShow() {
        val podcastId = podcasts.addPodcast(SHOW_TITLE, "https://example.com/feed", null, null, null, null)
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = EPISODE_ID,
                    podcastId = podcastId,
                    guid = EPISODE_ID,
                    title = EPISODE_TITLE,
                    descriptionHtml = null,
                    link = null,
                    audioUrl = "https://example.com/$EPISODE_ID.mp3",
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

    private fun miniViewModel(connection: PlaybackConnection): MiniPlayerViewModel =
        MiniPlayerViewModel(episodes, podcasts, connection)

    @Test
    fun `home shows the mini player while an episode is playing`() {
        val connection = FakeConnection(context, scope)
        val queue = QueueRepository(database.podcastDao(), clock)
        val home = HomeViewModel(
            podcasts = podcasts,
            episodes = episodes,
            refreshJobs = RefreshCoordinator(
                refresher = FakeRefresher(),
                scheduler = NoopRefreshScheduler(),
                podcasts = podcasts,
                settings = settings,
                clock = clock,
                scope = scope,
            ),
            connection = connection,
            coordinator = PlaybackCoordinator(connection, queue, episodes, settings),
            clock = clock,
        )

        composeRule.setContent {
            HomeScreen(
                navigator = navigator,
                controller = controller,
                viewModel = home,
                miniPlayerViewModel = miniViewModel(connection),
            )
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("mini-player-row").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("mini-player-row").assertIsDisplayed()
    }

    @Test
    fun `subscriptions hides the mini player while an episode is playing`() {
        val viewModel = SubscriptionsViewModel(podcasts)
        composeRule.setContent {
            SubscriptionsScreen(
                navigator = navigator,
                controller = controller,
                viewModel = viewModel,
            )
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText(SHOW_TITLE)).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("mini-player-row").assertDoesNotExist()
    }

    private companion object {
        const val EPISODE_ID = "mini-player-placement-episode"
        const val EPISODE_TITLE = "Mini player placement episode"
        const val SHOW_TITLE = "Mini player placement show"
    }
}
