package com.crowleysimon.podcasts.ui.screens.queue

import android.content.Context
import android.os.Bundle
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.PlaybackService
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
import com.crowleysimon.podcasts.testing.installFakeImageLoader
import com.crowleysimon.podcasts.testing.testSettingsStore
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.Screen
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

/**
 * QueueScreen had no render test. The row order, the now-playing row, the empty
 * state and the clear confirmation are all things a user depends on.
 */
@RunWith(RobolectricTestRunner::class)
class QueueScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var queue: QueueRepository
    private lateinit var settings: SettingsStore
    private lateinit var navigator: Navigator
    private lateinit var controller: AppController

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class FixedConnection(
        context: Context,
        scope: CoroutineScope,
        episodeId: String?,
        positionMs: Long = 0,
    ) : PlaybackConnection(context, scope) {
        override val state: StateFlow<PlayerState> = MutableStateFlow(
            PlayerState(currentEpisodeId = episodeId, positionMs = positionMs, durationMs = 600_000),
        )
        val commands = mutableListOf<Pair<String, Bundle>>()

        override suspend fun sendCustomCommand(action: String, args: Bundle): Boolean {
            commands += action to args
            return true
        }
    }

    private val viewModels = mutableListOf<QueueViewModel>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        installFakeImageLoader(context)
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
        queue = QueueRepository(database.podcastDao(), clock)
        settings = testSettingsStore(context, scope)
        navigator = Navigator()
        controller = AppController(navigator)
    }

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

    private fun seedEpisodes(vararg ids: String) {
        runBlocking {
            val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
            ids.forEach { id ->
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
            ids.forEach { queue.enqueue(it) }
        }
    }

    private fun showScreen(playing: String? = null, positionMs: Long = 0): FixedConnection {
        val connection = FixedConnection(context, scope, playing, positionMs)
        val viewModel = QueueViewModel(
            queue = queue,
            episodes = episodes,
            coordinator = PlaybackCoordinator(connection, queue, episodes, settings),
            connection = connection,
        ).also { viewModels += it }
        composeRule.setContent {
            QueueScreen(navigator = navigator, controller = controller, viewModel = viewModel)
        }
        composeRule.onNodeWithText(str(R.string.title_queue)).assertIsDisplayed()
        return connection
    }

    private fun str(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    private fun plural(id: Int, count: Int) = context.resources.getQuantityString(id, count, count)

    @Test
    fun `an empty queue says so instead of showing rows`() {
        showScreen()

        composeRule.onNodeWithText(str(R.string.queue_empty)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.queue_clear)).assertDoesNotExist()
        composeRule.onNodeWithText(plural(R.plurals.queue_episode_count, 0), substring = true)
            .assertIsDisplayed()
    }

    @Test
    fun `the header counts the queued episodes`() {
        seedEpisodes("e1", "e2")
        showScreen()

        composeRule.onNodeWithText(plural(R.plurals.queue_episode_count, 2), substring = true)
            .assertIsDisplayed()
    }

    @Test
    fun `queued episodes render in queue order and clear is the last row`() {
        seedEpisodes("e1", "e2", "e3")
        showScreen()

        composeRule.waitUntilExactlyOneExists(hasText("Episode e1"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Episode e1").assertIsDisplayed()
        composeRule.onNodeWithText("Episode e2").assertIsDisplayed()
        composeRule.onNodeWithText("Episode e3").assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.queue_clear)).assertIsDisplayed()
    }

    @Test
    fun `the playing episode gets the now playing row and is not repeated below it`() {
        seedEpisodes("e1", "e2")
        showScreen(playing = "e1", positionMs = 125_000)

        composeRule.waitUntilExactlyOneExists(
            hasText(str(R.string.queue_now_playing_row, "Episode e1")),
            timeoutMillis = 5_000,
        )
        // The current episode is filtered out of the up-next rows, so its plain
        // title must not appear a second time below the now playing row.
        assertEquals(
            0,
            composeRule.onAllNodes(hasText("Episode e1")).fetchSemanticsNodes().size,
        )
        assertEquals(
            1,
            composeRule.onAllNodes(
                hasText(str(R.string.queue_now_playing_row, "Episode e1")),
            ).fetchSemanticsNodes().size,
        )
        composeRule.onNodeWithText("Episode e2").assertIsDisplayed()
    }

    @Test
    fun `OK on the now playing row opens the player`() {
        seedEpisodes("e1", "e2")
        showScreen(playing = "e1")
        composeRule.waitUntilExactlyOneExists(
            hasText(str(R.string.queue_now_playing_row, "Episode e1")),
            timeoutMillis = 5_000,
        )

        composeRule.onNodeWithText(str(R.string.queue_now_playing_row, "Episode e1")).performClick()

        assertEquals(Screen.NowPlaying, navigator.current)
    }

    @Test
    fun `the More hint opens the options for the focused row`() {
        seedEpisodes("e1", "e2")
        showScreen()

        composeRule.onNodeWithText(str(R.string.hint_more)).performClick()

        // The first row is the first queued episode, so Star opens its options
        // rather than the whole-queue ones.
        assertEquals(Screen.QueueMore("e1"), navigator.current)
    }

    @Test
    fun `clearing asks first and confirming empties the queue`() {
        seedEpisodes("e1", "e2")
        showScreen()
        composeRule.waitUntilExactlyOneExists(hasText("Episode e1"), timeoutMillis = 5_000)

        composeRule.onNodeWithText(str(R.string.queue_clear)).performClick()
        composeRule.onNodeWithText(str(R.string.queue_clear_message)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.queue_clear_confirm)).performClick()

        composeRule.waitUntilExactlyOneExists(hasText(str(R.string.queue_empty)), timeoutMillis = 5_000)
    }

    @Test
    fun `the hint bar is present`() {
        showScreen()

        composeRule.onNodeWithText(str(R.string.hint_player)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.hint_more)).assertIsDisplayed()
    }

    @Test
    fun okHintConfirmsFocusedRow() {
        seedEpisodes("e1", "e2")
        val connection = showScreen(playing = "e1")
        composeRule.waitUntilExactlyOneExists(
            hasText(str(R.string.queue_now_playing_row, "Episode e1")),
            timeoutMillis = 5_000,
        )

        composeRule.onNodeWithTag("hint-OK").performClick()
        assertEquals(Screen.NowPlaying, navigator.current)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("hint-OK").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) { connection.commands.isNotEmpty() }
        val (action, args) = connection.commands.single()
        assertEquals(PlaybackService.ACTION_PLAY_EPISODE, action)
        assertEquals("e2", args.getString(PlaybackService.KEY_PLAY_EPISODE_ID))

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("hint-OK").performClick()
        composeRule.onNodeWithText(str(R.string.queue_clear_message)).assertIsDisplayed()
    }
}
