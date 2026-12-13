package com.crowleysimon.podcasts

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.testing.PlaybackServiceRule
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.testMp3CodecConfig
import com.crowleysimon.podcasts.testing.writeSilenceWav
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Queue actions against the real service: OK on an Up Next row promotes and
 * starts playback (Q-2), the clear-queue dialog's Cancel and confirm arms
 * (Q-3), and every Queue options mutation (Q-5: play next, move up/down, add
 * to top, remove, open episode, mark all played and clear).
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class QueueActionsFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val playbackRule = PlaybackServiceRule()

    @get:Rule(order = 2)
    val codecs = testMp3CodecConfig()

    @get:Rule(order = 3)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var connection: PlaybackConnection

    @Inject
    lateinit var coordinator: PlaybackCoordinator

    @Inject
    lateinit var queue: QueueRepository

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val playbackScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Before
    fun setUp() {
        hiltRule.inject()
        playbackRule.registerService()
        connection.connect()
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                playbackRule.withController(connection) { true } == true
            },
        ) { "the playback connection did not connect" }
        runBlocking {
            database.clearAllTables()
            val podcastId = podcasts.addPodcast(
                SHOW_TITLE,
                "https://example.com/feed",
                null,
                null,
                null,
                null,
            )
            lists.forEachIndexed { index, id ->
                val tone = writeSilenceWav(context, "$id.wav", seconds = 30)
                database.podcastDao().upsertEpisodes(
                    listOf(episode(id, podcastId, tone, publishedAt = (100 - index).toLong())),
                )
            }
            ids.forEach { queue.enqueue(it) }
        }
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                playbackRule.withController(connection) { it.mediaItemCount } == ids.size
            },
        ) { "the initial queue was not loaded into the player" }
        playbackRule.withController(connection) { controller ->
            controller.stop()
            controller.clearMediaItems()
        }
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                connection.state.value.currentEpisodeId == null
            },
        ) { "the playback timeline was not empty" }
    }

    @After
    fun tearDown() {
        playbackScope.cancel()
        playbackRule.releaseConnection(connection)
    }

    private fun episode(id: String, podcastId: String, file: File, publishedAt: Long) = EpisodeEntity(
        id = id,
        podcastId = podcastId,
        guid = id,
        title = "Queue episode $id",
        descriptionHtml = null,
        link = null,
        audioUrl = "https://example.com/$id.mp3",
        audioLengthBytes = null,
        audioMimeType = "audio/mpeg",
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
        downloadState = DownloadState.DOWNLOADED.name,
        downloadPath = file.absolutePath,
        downloadedBytes = file.length(),
        downloadTotalBytes = file.length(),
        downloadError = null,
        firstSeenAt = 1_000,
        updatedAt = 1_000,
    )

    private fun press(keyCode: Int) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode) }
        composeRule.waitForIdle()
    }

    private fun navDown(times: Int = 1) {
        repeat(times) { composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) } }
    }

    private fun navCenter() {
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    }

    private fun startPlaying(id: String) {
        playbackScope.launch { coordinator.playEpisode(id) }
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == id && connection.state.value.isPlaying
            },
        ) { "episode $id did not start playing" }
    }

    private fun openQueue() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_STAR)
        composeRule.waitUntilExactlyOneExists(hasText("2 Queue"), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_2)
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith(QUEUE_MARKER) }) {
            "the Queue screen never opened"
        }
    }

    private fun openQueueOptions() {
        press(KeyEvent.KEYCODE_STAR)
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("Queue options") }) {
            "the Queue options screen never opened"
        }
        // Wait for the episode-specific menu: the first frame can render the
        // whole-queue fallback while the entries flow catches up, and pressing a
        // number then would hit the wrong action.
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("1 Play next") }) {
            "the episode-specific Queue options never rendered"
        }
    }

    private fun anyNodeWith(text: String): Boolean = runCatching {
        composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)

    private fun order(): List<String> = runBlocking { queue.queueEntries().map { it.episodeId } }

    private fun awaitOrder(expected: List<String>) {
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { order() == expected }) {
            "the queue order never became $expected, got ${order()}"
        }
    }

    // ------------------------------------------------------ Q-2: Up Next jump

    @Test
    fun okOnAnUpNextRowPromotesItAndStartsPlayback() {
        startPlaying(A)
        openQueue()

        // Items: Current(A), Up Next(B), Up Next(C), Clear -> one Down reaches B.
        navDown(1)
        navCenter()

        // jumpTo promotes B to the queue head and starts it.
        awaitOrder(listOf(B, A, C))
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == B && connection.state.value.isPlaying
            },
        ) { "OK on the Up Next row did not start B; state=${connection.state.value}" }
    }

    // ---------------------------------------------------------- Q-3: dialog

    @Test
    fun cancelKeepsTheQueueAndConfirmClearsIt() {
        openQueue()

        // No current episode after the fresh start: Up Next(A), Up Next(B),
        // Up Next(C), Clear -> three Downs reach Clear.
        navDown(3)
        navCenter()
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("Remove every episode from the queue?") }) {
            "the clear dialog never opened"
        }
        composeRule.onNodeWithText("Cancel").performClick()
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { !anyNodeWith("Remove every episode from the queue?") }) {
            "Cancel did not dismiss the dialog"
        }
        assertEquals("Cancel must keep every queue entry", ids, order())

        // Re-open and confirm.
        navCenter()
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("Remove every episode from the queue?") }) {
            "the clear dialog did not re-open"
        }
        composeRule.onNodeWithText("Clear").performClick()
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { order().isEmpty() }) {
            "confirming did not empty the queue, got ${order()}"
        }
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                anyNodeWith("Queue is empty — use Add to queue on an episode")
            },
        ) { "the empty state never rendered" }
    }
    // ------------------------------------------------- Q-5: Queue options

    @Test
    fun playNextMovesTheChosenRowToTheFront() {
        startPlaying(A)
        openQueue()
        navDown(2)
        openQueueOptions()
        composeRule.onNodeWithText("1 Play next").assertIsDisplayed()

        press(KeyEvent.KEYCODE_1)
        awaitOrder(listOf(A, C, B))
    }

    @Test
    fun moveDownAndMoveUpReorderTheChosenRow() {
        startPlaying(A)
        openQueue()
        navDown(1)
        openQueueOptions()
        // Move B down, then the same row up again: a fresh state delta each way,
        // on one QueueMore session, so no restored-selection ambiguity.
        press(KeyEvent.KEYCODE_3)
        awaitOrder(listOf(A, C, B))

        press(KeyEvent.KEYCODE_2)
        awaitOrder(listOf(A, B, C))
    }

    @Test
    fun addToTopMovesTheRowToTheHead() {
        startPlaying(A)
        openQueue()
        navDown(2)
        openQueueOptions()
        press(KeyEvent.KEYCODE_5)
        awaitOrder(listOf(C, A, B))
    }

    @Test
    fun removeDropsExactlyTheChosenRow() {
        startPlaying(A)
        openQueue()
        navDown(1)
        openQueueOptions()
        press(KeyEvent.KEYCODE_4)
        awaitOrder(listOf(A, C))
    }

    @Test
    fun openEpisodeNavigatesToTheChosenRow() {
        startPlaying(A)
        openQueue()
        navDown(2)
        openQueueOptions()
        press(KeyEvent.KEYCODE_6)

        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("1 Play/Resume") }) {
            "Open episode did not reach the episode screen"
        }
        composeRule.onNodeWithText("Queue episode $C").assertIsDisplayed()
    }

    @Test
    fun markAllPlayedAndClearEmptiesTheQueueAndFlagsEveryEpisode() {
        openQueue()
        // No current episode: the Clear row is the last (fourth) row.
        navDown(3)
        press(KeyEvent.KEYCODE_STAR)
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                anyNodeWith("2 Mark all played and clear")
            },
        ) { "the whole-queue Queue options never opened" }
        composeRule.onNodeWithText("2 Mark all played and clear").assertIsDisplayed()

        press(KeyEvent.KEYCODE_2)
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                anyNodeWith("Mark every queued episode played and clear the queue?")
            },
        ) { "the mark-all-played-and-clear confirmation dialog never opened" }
        composeRule.onNodeWithText("Mark & clear").performClick()
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { order().isEmpty() }) {
            "the whole-queue clear did not empty the queue"
        }
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                ids.all { runBlocking { database.podcastDao().getEpisode(it)?.played } == true }
            },
        ) { "every queue episode must be marked played" }
    }

    private companion object {
        const val SHOW_TITLE = "Queue Actions Show"
        const val A = "queue-a"
        const val B = "queue-b"
        const val C = "queue-c"
        const val QUEUE_MARKER = "Clear queue"
        val ids = listOf(A, B, C)
        val lists = ids
    }
}
