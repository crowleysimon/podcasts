package com.crowleysimon.podcasts

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.testing.PlaybackServiceRule
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.testMp3CodecConfig
import com.crowleysimon.podcasts.testing.writeSilenceWav
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.File
import javax.inject.Inject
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
 * The Call key's behavioural branches through the real activity and the real
 * media service: resume-when-idle (most recent in-progress episode, then the
 * queue head, then a no-op — GK-2) and the text-field gate that suppresses the
 * action (GK-4) and is restored when the field's screen is disposed (FC-5).
 *
 * `CallKeyConsumeTest` already proves the event is consumed; these tests prove
 * *what Call does*, which needs the service running and real Room state.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class GlobalKeyMapFlowTest {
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
    lateinit var queue: QueueRepository

    private val context: Context = ApplicationProvider.getApplicationContext()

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
            val resumeFile = writeSilenceWav(context, RESUME_FILE, seconds = TONE_SECONDS)
            val headFile = writeSilenceWav(context, HEAD_FILE, seconds = TONE_SECONDS)
            database.podcastDao().upsertEpisodes(
                listOf(
                    episode(
                        RESUME_ID,
                        RESUME_TITLE,
                        podcastId,
                        resumeFile,
                        publishedAt = 2_000,
                        playbackPositionMs = RESUME_POSITION_MS,
                        lastPlayedAt = RESUME_LAST_PLAYED_AT,
                    ),
                    episode(
                        HEAD_ID,
                        HEAD_TITLE,
                        podcastId,
                        headFile,
                        publishedAt = 1_000,
                    ),
                ),
            )
        }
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
        playbackRule.releaseConnection(connection)
    }

    private fun episode(
        id: String,
        title: String,
        podcastId: String,
        file: File,
        publishedAt: Long,
        playbackPositionMs: Long = 0,
        lastPlayedAt: Long? = null,
    ) = EpisodeEntity(
        id = id,
        podcastId = podcastId,
        guid = id,
        title = title,
        descriptionHtml = null,
        link = null,
        audioUrl = "https://example.com/$id.mp3",
        audioLengthBytes = null,
        audioMimeType = "audio/mpeg",
        durationSeconds = DECLARED_SECONDS,
        publishedAt = publishedAt,
        imageUrl = null,
        seasonNumber = null,
        episodeNumber = null,
        chaptersUrl = null,
        played = false,
        playedAt = null,
        playbackPositionMs = playbackPositionMs,
        lastPlayedAt = lastPlayedAt,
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
    }

    private fun waitHome() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
    }

    private fun isPlaying(id: String): Boolean =
        connection.state.value.currentEpisodeId == id && connection.state.value.isPlaying

    private fun mediaIds(): List<String> = playbackRule.withController(connection) { controller ->
        (0 until controller.mediaItemCount).map { controller.getMediaItemAt(it).mediaId }
    } ?: emptyList()

    private fun openAddUrl() {
        waitHome()
        press(KeyEvent.KEYCODE_STAR)
        composeRule.waitUntilExactlyOneExists(hasText("1 Refresh now"), timeoutMillis = 5_000)
        // The numbered shortcut is focus-independent; Down presses are not,
        // because focus lands on the More list asynchronously.
        press(KeyEvent.KEYCODE_5)
        composeRule.waitUntilExactlyOneExists(hasText("URL: ", substring = true), timeoutMillis = 5_000)
    }

    // ------------------------------------------------------- GK-2: resume when idle

    @Test
    fun callWithNothingPlayingResumesTheMostRecentInProgressEpisode() {
        waitHome()

        press(KeyEvent.KEYCODE_CALL)

        check(playbackRule.pumpUntil(timeoutMs = 15_000) { isPlaying(RESUME_ID) }) {
            "Call did not resume the in-progress episode; state=${connection.state.value}"
        }
        assertEquals(
            "the queue head must not win over an in-progress episode",
            RESUME_ID,
            connection.state.value.currentEpisodeId,
        )
    }

    @Test
    fun callWithNothingInProgressPlaysTheQueueHead() {
        runBlocking {
            val episode = database.podcastDao().getEpisode(RESUME_ID)!!
            database.podcastDao().upsertEpisodes(
                listOf(episode.copy(playbackPositionMs = 0, lastPlayedAt = null)),
            )
            queue.enqueue(HEAD_ID)
        }
        // The synchronizer loads the persisted queue into the player as soon as
        // the queue flow emits, which would leave the queue head as the current
        // (paused) item and route Call down the toggle branch. Emptying the
        // player's timeline afterwards puts the coordinator's own queue-head
        // fallback — the branch this test is about — back in charge; Room still
        // holds the queue.
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { mediaIds() == listOf(HEAD_ID) }) {
            "the persisted queue never reached the player timeline, got ${mediaIds()}"
        }
        playbackRule.withController(connection) { controller ->
            controller.stop()
            controller.clearMediaItems()
        }
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                connection.state.value.currentEpisodeId == null
            },
        ) { "the player timeline was not emptied; state=${connection.state.value}" }
        waitHome()

        press(KeyEvent.KEYCODE_CALL)

        check(playbackRule.pumpUntil(timeoutMs = 15_000) { isPlaying(HEAD_ID) }) {
            "Call did not fall back to the queue head; state=${connection.state.value}"
        }
        assertEquals(HEAD_ID, connection.state.value.currentEpisodeId)
    }

    @Test
    fun callWithNothingPlayingOrQueuedIsANoOp() {
        runBlocking { database.clearAllTables() }
        waitHome()

        val consumed = runCatching {
            var result = false
            composeRule.runOnUiThread { result = composeRule.activity.dispatchKey(KeyEvent.KEYCODE_CALL) }
            result
        }.getOrDefault(false)
        assertTrue("Call must still be consumed with nothing to resume", consumed)
        playbackRule.settle(500)

        assertEquals(
            "nothing must have started; state=${connection.state.value}",
            null,
            connection.state.value.currentEpisodeId,
        )
        composeRule.onNodeWithText("Podcasts").assertIsDisplayed()
    }

    // ------------------------------------------------- GK-4 / FC-5: the field gate

    @Test
    fun callWithTheAddUrlFieldFocusedDoesNotResume() {
        openAddUrl()

        val consumed = runCatching {
            var result = false
            composeRule.runOnUiThread { result = composeRule.activity.dispatchKey(KeyEvent.KEYCODE_CALL) }
            result
        }.getOrDefault(false)
        assertTrue("Call must still be consumed while the field is focused", consumed)
        // A positive start is what the mutation would produce; give it real
        // pump time before ruling it out rather than a bare settle.
        val started = playbackRule.pumpUntil(timeoutMs = 3_000) {
            connection.state.value.currentEpisodeId != null
        }

        assertTrue(
            "the field gate must suppress the global Call action; state=${connection.state.value}",
            !started,
        )
    }

    @Test
    fun callResumesAgainAfterLeavingTheAddUrlField() {
        openAddUrl()

        // AddUrl was pushed from More, so one Back lands there — and the
        // AddUrl screen's dispose handler is what re-enables the shortcuts.
        press(KeyEvent.KEYCODE_BACK)
        composeRule.waitUntilExactlyOneExists(hasText("1 Refresh now"), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_CALL)

        check(playbackRule.pumpUntil(timeoutMs = 15_000) { isPlaying(RESUME_ID) }) {
            "the gate was not restored on dispose, so Call stayed inert; state=${connection.state.value}"
        }
    }

    private companion object {
        const val SHOW_TITLE = "Global Key Map Show"
        const val RESUME_ID = "map-resume-episode"
        const val RESUME_TITLE = "Map resume episode"
        const val HEAD_ID = "map-queue-head"
        const val HEAD_TITLE = "Map queue head episode"
        const val RESUME_FILE = "map-resume-tone.wav"
        const val HEAD_FILE = "map-head-tone.wav"
        const val TONE_SECONDS = 60
        const val DECLARED_SECONDS = 1_800L
        const val RESUME_POSITION_MS = 35_000L
        const val RESUME_LAST_PLAYED_AT = 5_000L
    }
}
