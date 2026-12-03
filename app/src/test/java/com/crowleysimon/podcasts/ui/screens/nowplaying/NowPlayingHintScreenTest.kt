package com.crowleysimon.podcasts.ui.screens.nowplaying

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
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
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.Screen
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
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NowPlayingHintScreenTest {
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

    private class NoopDownloadScheduler : DownloadScheduler {
        override fun enqueue(episodeId: String, expedited: Boolean) = Unit
        override fun cancel(episodeId: String) = Unit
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
            ),
        )
    }

    private fun showScreen() {
        val connection = FakeConnection(context, scope)
        val downloads = DownloadRepository(database.podcastDao(), clock, context)
        val viewModel = NowPlayingViewModel(
            episodes = episodes,
            podcasts = podcasts,
            chapters = ChapterRepository(database.podcastDao(), clock),
            queue = QueueRepository(database.podcastDao(), clock),
            downloads = downloads,
            enqueuer = DownloadEnqueuer(downloads, NoopDownloadScheduler()),
            coordinator = PlaybackCoordinator(
                connection,
                QueueRepository(database.podcastDao(), clock),
                episodes,
                settings,
            ),
            connection = connection,
            settings = settings,
        )
        composeRule.setContent {
            NowPlayingScreen(navigator = navigator, controller = controller, viewModel = viewModel)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText(EPISODE_TITLE)).fetchSemanticsNodes().size == 1
        }
    }

    @Test
    fun `the horizontal hint follows the focused row`() {
        showScreen()

        composeRule.onNodeWithText("OK").assertDoesNotExist()
        composeRule.onNodeWithText("◀▶").assertIsDisplayed()
        composeRule.onNodeWithText("Seek").assertIsDisplayed()
        composeRule.onNodeWithText("Adjust").assertDoesNotExist()
        assertEquals(1, composeRule.onAllNodes(hasText("Play/Pause")).fetchSemanticsNodes().size)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }

        composeRule.onNodeWithText("◀▶").assertIsDisplayed()
        composeRule.onNodeWithText("Adjust").assertIsDisplayed()
        composeRule.onNodeWithText("Seek").assertDoesNotExist()

        // Wrap up from Transport to Download, which has no horizontal action.
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }

        composeRule.onNodeWithText("◀▶").assertDoesNotExist()
        composeRule.onNodeWithText("Seek").assertDoesNotExist()
        composeRule.onNodeWithText("Adjust").assertDoesNotExist()
        composeRule.onNodeWithText("Play/Pause").assertIsDisplayed()
    }

    @Test
    fun `tapping the Adjust hint steps the focused speed row`() {
        showScreen()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithText("Adjust").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking { episodes.getEpisode(EPISODE_ID)?.speedOverride != null }
        }
        assertEquals(1.05f, runBlocking { episodes.getEpisode(EPISODE_ID)?.speedOverride })
    }

    @Test
    fun `the header shows the show name once`() {
        showScreen()

        val showNameNodes = composeRule.onAllNodes(hasText("Show") or hasText("  Show"))
        assertEquals(1, showNameNodes.fetchSemanticsNodes().size)
        composeRule.onNodeWithText("Now Playing").assertIsDisplayed()
    }

    @Test
    fun `the pound hint closes the player`() {
        showScreen()

        composeRule.onNodeWithText("Close").assertIsDisplayed()
        composeRule.onNodeWithText("Player").assertDoesNotExist()
    }

    private companion object {
        const val EPISODE_ID = "now-playing-hint-episode"
        const val EPISODE_TITLE = "Now playing hint episode"
    }
}
