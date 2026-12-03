package com.crowleysimon.podcasts.ui.screens.show

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeListItem
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.ui.components.EpisodeRow
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.Screen
import com.crowleysimon.podcasts.work.RefreshSummary
import com.crowleysimon.podcasts.work.Refresher
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
import com.crowleysimon.podcasts.testing.testSettingsStore
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class ShowScreenFocusTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var settings: SettingsStore
    private lateinit var connection: PlaybackConnection
    private lateinit var navigator: Navigator
    private lateinit var controller: AppController

    private val clock = Clock.fixed(Instant.parse("2026-09-14T10:00:00Z"), ZoneId.of("UTC"))

    private class FakeRefresher : Refresher {
        override suspend fun refreshAll(): RefreshSummary = RefreshSummary(0, 0)
        override suspend fun refreshFeed(podcastId: String): RefreshSummary = RefreshSummary(0, 0)
    }

    private class NoopDownloadScheduler : DownloadScheduler {
        override fun enqueue(episodeId: String, expedited: Boolean) = Unit
        override fun cancel(episodeId: String) = Unit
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
        connection = PlaybackConnection(context, scope)
        navigator = Navigator()
        controller = AppController(navigator)
    }

    private val viewModels = mutableListOf<ShowViewModel>()

    @After
    fun tearDown() {
        viewModels.forEach { it.viewModelScope.cancel() }
        drainMainLooperUntil { viewModels.all { it.viewModelScope.coroutineContext[Job]?.isCompleted == true } }
        runBlocking {
            viewModels.forEach { it.viewModelScope.coroutineContext[Job]?.join() }
        }
        scope.cancel()
        database.close()
    }

    private suspend fun seedShow(): String {
        val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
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
                EpisodeEntity(
                    id = PLAYED_EPISODE_ID,
                    podcastId = podcastId,
                    guid = PLAYED_EPISODE_ID,
                    title = PLAYED_EPISODE_TITLE,
                    descriptionHtml = null,
                    link = null,
                    audioUrl = "https://example.com/$PLAYED_EPISODE_ID.mp3",
                    audioLengthBytes = null,
                    audioMimeType = null,
                    durationSeconds = 600,
                    publishedAt = 500,
                    imageUrl = null,
                    seasonNumber = null,
                    episodeNumber = null,
                    chaptersUrl = null,
                    played = true,
                    playedAt = 1_000,
                    playbackPositionMs = 0,
                    lastPlayedAt = null,
                    speedOverride = null,
                    downloadState = DownloadState.NONE.name,
                    downloadPath = null,
                    downloadedBytes = 0,
                    downloadTotalBytes = null,
                    downloadError = null,
                    firstSeenAt = 500,
                    updatedAt = 500,
                ),
            ),
        )
        return podcastId
    }

    private fun setScreen(podcastId: String, withDefaultRow: Boolean = false) {
        val downloads = DownloadRepository(database.podcastDao(), clock, context)
        val viewModel = ShowViewModel(
            podcasts = podcasts,
            episodes = episodes,
            refresher = FakeRefresher(),
            coordinator = PlaybackCoordinator(
                connection,
                QueueRepository(database.podcastDao(), clock),
                episodes,
                settings,
            ),
            enqueuer = DownloadEnqueuer(downloads, NoopDownloadScheduler()),
            storage = StorageManager(downloads, context), clock,
        ).also { viewModels += it }
        composeRule.setContent {
            val screen: @Composable () -> Unit = {
                ShowScreen(
                    podcastId = podcastId,
                    navigator = navigator,
                    controller = controller,
                    viewModel = viewModel,
                )
            }
            if (withDefaultRow) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.weight(1f)) { screen() }
                    EpisodeRow(
                        item = DEFAULT_ROW_ITEM,
                        focused = false,
                        now = 1_000,
                        onClick = {},
                    )
                }
            } else {
                screen()
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText(EPISODE_TITLE)).fetchSemanticsNodes().size == 1
        }
    }

    @Test
    @Config(qualifiers = "w200dp-h800dp")
    fun `show rows omit the podcast title while a default row keeps it`() {
        val podcastId = runBlocking { seedShow() }
        setScreen(podcastId, withDefaultRow = true)

        composeRule.waitUntilExactlyOneExists(
            hasText(DEFAULT_ROW_PODCAST_TITLE),
            timeoutMillis = 5_000,
        )

        // Home and Search use the default row, so they keep labelling each
        // episode with the show it came from.
        composeRule.onNodeWithText(DEFAULT_ROW_PODCAST_TITLE, useUnmergedTree = true)
            .assertIsDisplayed()

        // The Show screen is already that show, so its rows contribute no
        // podcast-title node; only the default row above does.
        assertEquals(
            1,
            composeRule.onAllNodes(hasTestTag("podcast-title"), useUnmergedTree = true)
                .fetchSemanticsNodes().size,
        )
    }

    @Test
    fun `the first episode has focus so OK opens it`() {
        val podcastId = runBlocking { seedShow() }
        setScreen(podcastId)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        assertEquals(Screen.Episode(EPISODE_ID), navigator.current)
    }

    @Test
    fun `up from the first row reaches the filter`() {
        val podcastId = runBlocking { seedShow() }
        setScreen(podcastId)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }

        composeRule.waitUntilExactlyOneExists(hasText("Filter: Unplayed"), timeoutMillis = 5_000)
    }

    @Test
    fun leftAndRightMoveTheFilterInOppositeDirections() {
        val podcastId = runBlocking { seedShow() }
        setScreen(podcastId)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitUntilExactlyOneExists(hasText("Adjust"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Filter: All").assertIsDisplayed()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitUntilExactlyOneExists(hasText("Filter: Unplayed"), timeoutMillis = 5_000)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitUntilExactlyOneExists(hasText("Filter: All"), timeoutMillis = 5_000)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitUntilExactlyOneExists(hasText("Filter: Unplayed"), timeoutMillis = 5_000)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitUntilExactlyOneExists(hasText("Filter: Downloaded"), timeoutMillis = 5_000)
    }

    @Test
    fun `the focused filter shows cycling hints and OK updates the filter`() {
        val podcastId = runBlocking { seedShow() }
        setScreen(podcastId)

        composeRule.waitUntilExactlyOneExists(hasText("2 episodes"), timeoutMillis = 5_000)
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitUntilExactlyOneExists(hasText("Adjust"), timeoutMillis = 5_000)

        composeRule.onNodeWithText("OK").assertDoesNotExist()
        composeRule.onNodeWithText("Cycle").assertDoesNotExist()
        composeRule.onNodeWithText("◀▶").assertIsDisplayed()
        composeRule.onNodeWithText("Adjust").assertIsDisplayed()
        composeRule.onNodeWithText("Down").assertIsDisplayed()
        composeRule.onNodeWithText("List").assertIsDisplayed()
        composeRule.onNodeWithText("Open").assertDoesNotExist()
        composeRule.onNodeWithText("Play/Pause").assertDoesNotExist()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.waitUntilExactlyOneExists(hasText("Filter: Unplayed"), timeoutMillis = 5_000)
        composeRule.waitUntilExactlyOneExists(hasText("2 episodes"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Adjust").assertIsDisplayed()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }

        composeRule.waitUntilExactlyOneExists(hasText("Play/Pause"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Adjust").assertDoesNotExist()
        composeRule.onNodeWithText("Open").assertDoesNotExist()
        composeRule.onNodeWithText("Player").assertIsDisplayed()
        composeRule.onNodeWithText("More").assertIsDisplayed()
    }

    @Test
    fun `filter changes keep the total and show a filter-specific empty state`() {
        val podcastId = runBlocking {
            val id = seedShow()
            episodes.markAllPlayed(id)
            id
        }
        setScreen(podcastId)

        composeRule.waitUntilExactlyOneExists(hasText("2 episodes"), timeoutMillis = 5_000)
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.waitUntilExactlyOneExists(hasText("Filter: Unplayed"), timeoutMillis = 5_000)
        composeRule.waitUntilExactlyOneExists(hasText("No unplayed episodes"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("2 episodes").assertIsDisplayed()
        composeRule.onNodeWithText("Filter: Unplayed").assertIsDisplayed()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.waitUntilExactlyOneExists(hasText("Filter: Downloaded"), timeoutMillis = 5_000)
        composeRule.waitUntilExactlyOneExists(hasText("No downloaded episodes"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("2 episodes").assertIsDisplayed()
        composeRule.onNodeWithText("Filter: Downloaded").assertIsDisplayed()
    }

    private companion object {
        const val EPISODE_ID = "show-screen-episode"
        const val EPISODE_TITLE = "Show screen episode"
        const val PLAYED_EPISODE_ID = "show-screen-played-episode"
        const val PLAYED_EPISODE_TITLE = "Show screen played episode"
        const val DEFAULT_ROW_PODCAST_TITLE = "Home row show"

        val DEFAULT_ROW_ITEM = EpisodeListItem(
            episode = EpisodeEntity(
                id = "home-row-episode",
                podcastId = "home-row-podcast",
                guid = "home-row-episode",
                title = "Home row episode",
                descriptionHtml = null,
                link = null,
                audioUrl = "https://example.com/home-row-episode.mp3",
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
            podcastTitle = DEFAULT_ROW_PODCAST_TITLE,
            podcastImageUrl = null,
            queued = false,
        )
    }
}
