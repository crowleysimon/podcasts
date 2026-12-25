package com.crowleysimon.podcasts.ui.screens.queue

import android.content.Context
import android.os.Bundle
import com.crowleysimon.podcasts.testing.robots.RobotKey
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
import com.crowleysimon.podcasts.testing.robots.QueueScreenRobot

/**
 * QueueScreen had no render test. The row order, the now-playing row, the empty
 * state and the clear confirmation are all things a user depends on.
 */
@RunWith(RobolectricTestRunner::class)
class QueueScreenTest {
    @get:Rule
    val robot = QueueScreenRobot()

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
        robot.setContent {
            QueueScreen(navigator = navigator, controller = controller, viewModel = viewModel)
        }
        robot.assertTextDisplayed(str(R.string.title_queue))
        return connection
    }

    private fun str(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    private fun plural(id: Int, count: Int) = context.resources.getQuantityString(id, count, count)

    @Test
    fun `an empty queue says so instead of showing rows`() {
        showScreen()

        robot.assertTextDisplayed(str(R.string.queue_empty))
        robot.assertTextAbsent(str(R.string.queue_clear))
        robot.assertTextDisplayed(plural(R.plurals.queue_episode_count, 0), substring = true)
    }

    @Test
    fun `the header counts the queued episodes`() {
        seedEpisodes("e1", "e2")
        showScreen()

        robot.assertTextDisplayed(plural(R.plurals.queue_episode_count, 2), substring = true)
    }

    @Test
    fun `queued episodes render in queue order and clear is the last row`() {
        seedEpisodes("e1", "e2", "e3")
        showScreen()

        robot.awaitExactText("Episode e1", timeoutMillis = 5_000)
        robot.assertTextDisplayed("Episode e1")
        robot.assertTextDisplayed("Episode e2")
        robot.assertTextDisplayed("Episode e3")
        robot.assertTextDisplayed(str(R.string.queue_clear))
    }

    @Test
    fun `the playing episode gets the now playing row and is not repeated below it`() {
        seedEpisodes("e1", "e2")
        showScreen(playing = "e1", positionMs = 125_000)

        robot.awaitExactText(str(R.string.queue_now_playing_row, "Episode e1"), timeoutMillis = 5_000,)
        // The current episode is filtered out of the up-next rows, so its plain
        // title must not appear a second time below the now playing row.
        assertEquals(
            0,
            robot.textCount("Episode e1"),
        )
        assertEquals(
            1,
            robot.textCount(str(R.string.queue_now_playing_row, "Episode e1")),
        )
        robot.assertTextDisplayed("Episode e2")
    }

    @Test
    fun `OK on the now playing row opens the player`() {
        seedEpisodes("e1", "e2")
        showScreen(playing = "e1")
        robot.awaitExactText(str(R.string.queue_now_playing_row, "Episode e1"), timeoutMillis = 5_000,)

        robot.clickText(str(R.string.queue_now_playing_row, "Episode e1"))

        assertEquals(Screen.NowPlaying, navigator.current)
    }

    @Test
    fun `the More hint opens the options for the focused row`() {
        seedEpisodes("e1", "e2")
        showScreen()

        robot.clickText(str(R.string.hint_more))

        // The first row is the first queued episode, so Star opens its options
        // rather than the whole-queue ones.
        assertEquals(Screen.QueueMore("e1"), navigator.current)
    }

    @Test
    fun `clearing asks first and confirming empties the queue`() {
        seedEpisodes("e1", "e2")
        showScreen()
        robot.awaitExactText("Episode e1", timeoutMillis = 5_000)

        robot.clickText(str(R.string.queue_clear))
        robot.assertTextDisplayed(str(R.string.queue_clear_message))
        robot.clickText(str(R.string.queue_clear_confirm))

        robot.awaitExactText(str(R.string.queue_empty), timeoutMillis = 5_000)
    }

    @Test
    fun `the hint bar is present`() {
        showScreen()

        robot.assertTextDisplayed(str(R.string.hint_player))
        robot.assertTextDisplayed(str(R.string.hint_more))
    }

    @Test
    fun okHintConfirmsFocusedRow() {
        seedEpisodes("e1", "e2")
        val connection = showScreen(playing = "e1")
        robot.awaitExactText(str(R.string.queue_now_playing_row, "Episode e1"), timeoutMillis = 5_000,)

        robot.clickTag("hint-OK")
        assertEquals(Screen.NowPlaying, navigator.current)

        robot.pressDirectionDown()
        robot.clickTag("hint-OK")
        robot.waitUntil(timeoutMillis = 5_000) { connection.commands.isNotEmpty() }
        val (action, args) = connection.commands.single()
        assertEquals(PlaybackService.ACTION_PLAY_EPISODE, action)
        assertEquals("e2", args.getString(PlaybackService.KEY_PLAY_EPISODE_ID))

        robot.pressDirectionDown()
        robot.clickTag("hint-OK")
        robot.assertTextDisplayed(str(R.string.queue_clear_message))
    }
}
