package com.crowleysimon.podcasts.ui.screens.queue

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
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
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
import com.crowleysimon.podcasts.testing.testSettingsStore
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
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * QueueMoreScreen had no render test. It has two distinct action sets — whole
 * queue versus one episode — and the wrong set showing up is a real bug.
 */
@RunWith(RobolectricTestRunner::class)
class QueueMoreScreenTest {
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

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private val viewModels = mutableListOf<QueueViewModel>()
    private var closed = 0

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
        queue = QueueRepository(database.podcastDao(), clock)
        settings = testSettingsStore(context, scope)
        navigator = Navigator()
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

    private fun showScreen(episodeId: String?) {
        val connection = PlaybackConnection(context, scope)
        val viewModel = QueueViewModel(
            queue = queue,
            episodes = episodes,
            coordinator = PlaybackCoordinator(connection, queue, episodes, settings),
            connection = connection,
        ).also { viewModels += it }
        composeRule.setContent {
            QueueMoreScreen(
                episodeId = episodeId,
                navigator = navigator,
                onClose = { closed++ },
                viewModel = viewModel,
            )
        }
        composeRule.onNodeWithText(str(R.string.title_queue_options)).assertIsDisplayed()
    }

    private fun str(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    @Test
    fun `with no episode selected the whole-queue actions are offered`() {
        seedEpisodes("e1", "e2")
        showScreen(episodeId = null)

        composeRule.onNodeWithText("1 " + str(R.string.queue_clear)).assertIsDisplayed()
        composeRule.onNodeWithText("2 " + str(R.string.queue_mark_all_played_and_clear)).assertIsDisplayed()
        composeRule.onNodeWithText(
            str(R.string.queue_play_next),
            substring = true,
        ).assertDoesNotExist()
    }

    @Test
    fun `with an episode selected the reorder actions are offered`() {
        seedEpisodes("e1", "e2")
        showScreen(episodeId = "e1")

        composeRule.onNodeWithText("1 " + str(R.string.queue_play_next)).assertIsDisplayed()
        composeRule.onNodeWithText("2 " + str(R.string.queue_move_up)).assertIsDisplayed()
        composeRule.onNodeWithText("3 " + str(R.string.queue_move_down)).assertIsDisplayed()
        composeRule.onNodeWithText("4 " + str(R.string.queue_remove)).assertIsDisplayed()
        composeRule.onNodeWithText("5 " + str(R.string.queue_add_to_top)).assertIsDisplayed()
        composeRule.onNodeWithText("6 " + str(R.string.action_open_episode)).assertIsDisplayed()
        composeRule.onNodeWithText("1 " + str(R.string.queue_clear)).assertDoesNotExist()
    }

    @Test
    fun `an episode id that is not queued falls back to the whole-queue actions`() {
        seedEpisodes("e1")
        showScreen(episodeId = "not-queued")

        composeRule.onNodeWithText("1 " + str(R.string.queue_clear)).assertIsDisplayed()
    }

    @Test
    fun `opening the episode pushes it on the navigator`() {
        seedEpisodes("e1")
        showScreen(episodeId = "e1")

        composeRule.onNodeWithText("6 " + str(R.string.action_open_episode)).performClick()

        assertEquals(Screen.Episode("e1"), navigator.current)
    }

    @Test
    fun `clear asks first and confirming empties the queue`() {
        seedEpisodes("e1", "e2")
        showScreen(episodeId = null)

        composeRule.onNodeWithText("1 " + str(R.string.queue_clear)).performClick()
        composeRule.onNodeWithText(str(R.string.queue_clear_message)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.queue_clear_confirm)).performClick()

        composeRule.waitUntil(5_000) { runBlocking { queue.queueEntries().isEmpty() } }
        runBlocking { assertEquals(0, queue.queueEntries().size) }
    }

    @Test
    fun `the hint bar is hidden on queue options`() {
        seedEpisodes("e1")
        showScreen(episodeId = null)

        composeRule.onNodeWithTag("hint-bar").assertDoesNotExist()
        composeRule.onNodeWithText(str(R.string.hint_close)).assertDoesNotExist()
    }
}
