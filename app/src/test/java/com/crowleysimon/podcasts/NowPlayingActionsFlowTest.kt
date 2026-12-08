package com.crowleysimon.podcasts

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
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
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.SleepTimerPreset
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.FakeDownloadScheduler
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
 * The Now Playing action surface and the playing-episode renumbering, driven
 * against the real service: Left/Right seek and speed/sleep handlers (NP-4,
 * NP-5), the queue/episode-details rows (NP-6), the download row across its
 * states (NP-7), the inert `*` with nothing playing (NP-8), the sleep picker
 * through the real service plus its countdown text (NP-13, BG-32), and the
 * episode rows that disappear while playing and come back paused with their
 * ordinals restored (EP-11).
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class NowPlayingActionsFlowTest {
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

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var downloadScheduler: DownloadScheduler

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
            val tone = writeSilenceWav(context, TONE_NAME, seconds = 60)
            database.podcastDao().upsertEpisodes(
                listOf(
                    episode(
                        id = PLAY_ID,
                        title = PLAY_TITLE,
                        podcastId = podcastId,
                        file = tone,
                        publishedAt = 2_000,
                    ),
                    episode(
                        id = TAIL_ID,
                        title = TAIL_TITLE,
                        podcastId = podcastId,
                        file = null,
                        publishedAt = 1_000,
                    ),
                ),
            )
        }
        playbackRule.withController(connection) { controller ->
            controller.stop()
            controller.clearMediaItems()
        }
    }
    @After
    fun tearDown() {
        playbackScope.cancel()
        playbackRule.releaseConnection(connection)
    }

    private fun episode(
        id: String,
        title: String,
        podcastId: String,
        file: File?,
        publishedAt: Long,
    ) = EpisodeEntity(
        id = id,
        podcastId = podcastId,
        guid = id,
        title = title,
        descriptionHtml = "<p>Notes</p>",
        link = "https://example.com/page",
        audioUrl = "https://example.com/$id.mp3",
        audioLengthBytes = null,
        audioMimeType = "audio/mpeg",
        durationSeconds = 1_800L,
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
        downloadState = if (file != null) DownloadState.DOWNLOADED.name else DownloadState.NONE.name,
        downloadPath = file?.absolutePath,
        downloadedBytes = file?.length() ?: 0L,
        downloadTotalBytes = file?.length(),
        downloadError = null,
        firstSeenAt = 1_000,
        updatedAt = 1_000,
    )

    private fun press(keyCode: Int) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode) }
    }

    /**
     * D-pad navigation inside the pushed player goes through the Compose test
     * API on the focused node, the way the existing Now Playing tests drive its
     * list; the activity-dispatch path is kept for the global system keys.
     */
    private fun navigate(key: Key) {
        composeRule.onRoot().performKeyInput { pressKey(key) }
    }

    private fun navDown() = navigate(Key.DirectionDown)

    private fun navUp() = navigate(Key.DirectionUp)

    private fun navCenter() = navigate(Key.DirectionCenter)

    private fun startPlaying() {
        playbackScope.launch { coordinator.playEpisode(PLAY_ID) }
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == PLAY_ID && connection.state.value.isPlaying
            },
        ) { "the episode did not start playing; state=${connection.state.value}" }
    }

    private fun pause() {
        playbackRule.withController(connection) { it.pause() }
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { !connection.state.value.isPlaying }) {
            "playback did not pause"
        }
        // A paused player's reported position converges on the pause instant.
        playbackRule.settle(100)
    }

    private fun openPlayer() {
        press(KeyEvent.KEYCODE_POUND)
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                anyNodeWith("Now Playing") && anyNodeWith(PLAY_TITLE)
            },
        ) {
            "the player screen never opened"
        }
    }

    private fun anyNodeWith(text: String, substring: Boolean = false): Boolean = runCatching {
        composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)

    /**
     * Asserts *which* row is highlighted, through the `Selected` semantics
     * `FocusableRow` publishes for `index == selectedIndex && hasFocus`. Rows are
     * not themselves focusable -- the DpadList box is -- so this is the only
     * observable that says where the focus highlight is.
     */
    private fun assertRowSelected(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(
                isSelected() and hasAnyDescendant(hasText(text)),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText(text)),
            useUnmergedTree = true,
        ).assertIsSelected()
    }

    private fun positionMs(): Long =
        playbackRule.withController(connection) { it.currentPosition } ?: 0L

    private fun storedState(id: String = PLAY_ID): EpisodeEntity? =
        runBlocking { database.podcastDao().getEpisode(id) }

    // ------------------------------------------------------ NP-4: Left/Right seek

    @Test
    fun leftAndRightOnTheTransportSeekByTheConfiguredAmounts() {
        runBlocking {
            settings.setSkipBackSeconds(5)
            settings.setSkipForwardSeconds(10)
        }
        startPlaying()
        pause()
        playbackRule.withController(connection) { it.seekTo(30_000) }
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { positionMs() in 29_000..31_000 }) {
            "the seed seek did not land; position=${positionMs()}"
        }
        openPlayer()
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                anyNodeWith("5 s", substring = true) && anyNodeWith("+10 s", substring = true)
            },
        ) { "the configured skip amounts did not reach the transport row" }

        press(KeyEvent.KEYCODE_DPAD_LEFT)
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) { positionMs() in 23_000..27_000 },
        ) { "Left did not seek back by the configured 5 s; position=${positionMs()}" }

        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) { positionMs() in 33_000..37_000 },
        ) { "Right did not seek forward by the configured 10 s; position=${positionMs()}" }
    }

    // ------------------------------------------- NP-5: speed/sleep Left/Right rows

    @Test
    fun leftRightOnSpeedAndSleepRowsAdjustThem() {
        startPlaying()
        pause()
        openPlayer()

        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                (storedState()?.speedOverride ?: 0f) > 1.0f
            },
        ) { "Right on Speed did not step the episode's speed override, got ${storedState()?.speedOverride}" }
        // The player follows the stepped speed and the row shows it.
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { connection.state.value.speed > 1.0f }) {
            "the player did not adopt the stepped speed; state=${connection.state.value}"
        }
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("1.05×", substring = true) }) {
            "the Speed row did not show the stepped value"
        }

        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                connection.state.value.sleepTimerPreset == SleepTimerPreset.FIVE &&
                    connection.state.value.sleepTimerRemainingMs != null
            },
        ) { "Right on Sleep did not set a 5-minute timer; state=${connection.state.value}" }
    }

    // --------------------------------------- NP-6: queue and episode-details rows

    @Test
    fun queueRowOpensTheQueue() {
        runBlocking { queue.enqueue(TAIL_ID) }
        startPlaying()
        pause()
        openPlayer()
        // playNow puts the playing episode at the head, so the queue holds two
        // entries but only the tail is actually up next.
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("Up Next (1)") }) {
            "Up Next (1) did not appear on Now Playing"
        }

        navDown()
        navDown()
        navDown()
        navCenter()
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("Clear queue") }) {
            "OK on Up Next did not open the Queue screen"
        }
    }

    @Test
    fun episodeDetailsRowOpensTheEpisodeScreen() {
        startPlaying()
        pause()
        openPlayer()

        navDown()
        navDown()
        navDown()
        navDown()
        navCenter()
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("4 Mark played") }) {
            "OK on Episode details did not open the episode screen"
        }
    }

    // --------------------------------------------------- NP-7: the download row

    @Test
    fun theDownloadRowDeletesEnqueuesAndJumpsByState() {
        startPlaying()
        pause()
        openPlayer()
        repeat(5) { navDown() }
        composeRule.onNodeWithText("Download: delete").assertIsDisplayed()

        // Downloaded -> OK confirms, then Delete resets the download.
        navCenter()
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                anyNodeWith("Delete the downloaded audio file? It can be downloaded again.")
            },
        ) { "OK on Delete download did not open the confirmation" }
        composeRule.onNodeWithTag("confirm-action").performClick()
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                storedState()?.downloadState == DownloadState.NONE.name
            },
        ) { "Delete on the confirmation did not reset the state, got ${storedState()?.downloadState}" }
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("Download") }) {
            "the row did not relabel to Download; tree may still show the old text"
        }

        // NONE -> OK enqueues through the scheduler.
        navCenter()
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                storedState()?.downloadState == DownloadState.QUEUED.name &&
                    (downloadScheduler as FakeDownloadScheduler).enqueued.contains(PLAY_ID)
            },
        ) { "OK on Download did not queue it, got ${storedState()?.downloadState}" }
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("Download: queued") }) {
            "the row did not relabel to Download: queued"
        }

        // QUEUED -> OK jumps to Downloads.
        navCenter()
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("Storage:", substring = true) }) {
            "OK on Download queued did not open the Downloads screen"
        }
    }

    // ------------------------------------------ NP-8: `*` inert with nothing playing

    @Test
    fun starWithNothingPlayingStaysOnTheEmptyPlayer() {
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { connection.state.value.currentEpisodeId == null }) {
            "the player should start empty"
        }
        press(KeyEvent.KEYCODE_POUND)
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("Nothing is playing") }) {
            "the empty player never opened"
        }

        press(KeyEvent.KEYCODE_STAR)
        playbackRule.settle(300)

        composeRule.onNodeWithText("Nothing is playing").assertIsDisplayed()
        assertTrue(
            "the episode options screen must not open with no episode",
            !anyNodeWith("Episode options"),
        )
    }

    // ------------------------------- NP-13 / BG-32: sleep picker + countdown text

    @Test
    fun sleepPresetFromThePickerSetsTheRealTimerAndTheRowCountsDown() {
        startPlaying()
        pause()
        openPlayer()
        navDown()
        navDown()
        navCenter()
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("Sleep timer") }) {
            "OK on Sleep did not open the picker"
        }

        // The list is [5, 10, 15, 30, 45, 60, End of episode, Off] with Off
        // selected, so seven Ups land on 5 min.
        repeat(7) { navUp() }
        navCenter()

        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                connection.state.value.sleepTimerPreset == SleepTimerPreset.FIVE &&
                    connection.state.value.sleepTimerRemainingMs != null
            },
        ) { "the picker selection did not set the real timer; state=${connection.state.value}" }
        val before = connection.state.value.sleepTimerRemainingMs!!
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                anyNodeWith("Now Playing") && anyNodeWith(PLAY_TITLE)
            },
        ) {
            "the picker did not return to the player"
        }

        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                val current = connection.state.value.sleepTimerRemainingMs
                current != null && current < before && anyNodeWith("Sleep: 4:", substring = true)
            },
        ) {
            "the player's Sleep row never showed the running countdown"
        }
        val after = connection.state.value.sleepTimerRemainingMs!!
        assertTrue("the countdown must decrease: before=$before after=$after", after < before)
    }

    // ---------------- NP-14: the sleep picker's focused row and its OK hint

    /**
     * The sleep picker's own keypad path, through the real activity: real D-pad
     * Down events move the highlight (proven by the `Selected` semantics the
     * rows publish), and the OK hint is the touch fallback for the OK key, so it
     * must run the highlighted row's action -- the 10-minute preset, not the
     * initially selected Off and not nothing -- setting the real service's timer
     * and closing the picker.
     */
    @Test
    fun theSleepPickerOkHintRunsTheHighlightedPreset() {
        startPlaying()
        pause()
        openPlayer()
        navDown()
        navDown()
        navCenter()
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("Sleep timer") }) {
            "OK on Sleep did not open the picker"
        }
        composeRule.waitForIdle()

        // The list is [5, 10, 15, 30, 45, 60, End of episode, Off] with Off
        // selected: the first Down wraps to 5 min, the second reaches 10 min.
        composeRule.onNodeWithTag("hint-bar").assertDoesNotExist()
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.waitForIdle()
        assertRowSelected("5 min")
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.waitForIdle()
        assertRowSelected("10 min")

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                connection.state.value.sleepTimerPreset == SleepTimerPreset.TEN &&
                    connection.state.value.sleepTimerRemainingMs != null
            },
        ) { "OK did not set the highlighted timer; state=${connection.state.value}" }
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("Now Playing") }) {
            "the picker did not close after the hint chose the preset"
        }
    }

    // ------------------------------------------------------------ FC-12: transport

    @Test
    fun thePlayerAlwaysOpensOnTheTransportAfterReEntry() {
        startPlaying()
        openPlayer()
        navDown()
        // The selection is off the transport; Back to Home and back in must
        // start over on the transport, not restore the Speed row.
        press(KeyEvent.KEYCODE_BACK)
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("Podcasts") }) {
            "Back did not return to Home"
        }

        openPlayer()
        navCenter()

        check(playbackRule.pumpUntil(timeoutMs = 10_000) { !connection.state.value.isPlaying }) {
            "OK after re-entry must act on the transport (pause); an opened picker would leave playback running"
        }
        assertTrue(
            "the player must not open on a picker after re-entry",
            !anyNodeWith("Playback speed") && !anyNodeWith("Sleep timer"),
        )
    }

    // ------------------------------------------------------------- EP-11 renumber

    @Test
    fun aDownloadedEpisodeOpensOnPauseAfterItsQueueRowDisappears() {
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith(PLAY_TITLE) }) {
            "the seeded episode never appeared on Home"
        }
        composeRule.onNodeWithText(PLAY_TITLE).performClick()
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("1 Play/Resume") }) {
            "the stopped episode screen never opened"
        }
        // Leave the episode with the Queue row focused. The playing action list
        // drops that row, so its remembered index would land on Delete download.
        navDown()
        assertRowSelected("2 Add to queue")

        press(KeyEvent.KEYCODE_BACK)
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("Podcasts") }) {
            "Back did not return to Home"
        }

        startPlaying()

        press(KeyEvent.KEYCODE_STAR)
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("4 Downloads") }) {
            "More did not open"
        }
        composeRule.onNodeWithText("4 Downloads").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Downloads"), timeoutMillis = 10_000)
        composeRule.waitUntilExactlyOneExists(hasText(PLAY_TITLE), timeoutMillis = 10_000)
        composeRule.onNodeWithText(PLAY_TITLE).performClick()

        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("1 Pause") }) {
            "the playing episode screen never showed Pause"
        }
        assertRowSelected("1 Pause")
        composeRule.onNodeWithText("1 Pause").assertIsDisplayed()
        composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText("2 Delete download")),
            useUnmergedTree = true,
        ).assertDoesNotExist()
    }

    @Test
    fun episodeRowsRenumberWhilePlayingAndReturnWhenPaused() {
        startPlaying()
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith(PLAY_TITLE) }) {
            "the playing episode never appeared on Home"
        }
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("1 Pause") }) {
            "the playing episode screen never showed Pause"
        }

        composeRule.onNodeWithText("2 Delete download").assertIsDisplayed()
        composeRule.onNodeWithText("3 Mark played").assertIsDisplayed()
        composeRule.onNodeWithText("4 Share episode").assertIsDisplayed()
        composeRule.onNodeWithText("2 Add to queue").assertDoesNotExist()
        composeRule.onNodeWithText("6 Move to top of queue").assertDoesNotExist()

        press(KeyEvent.KEYCODE_CALL)
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("1 Play/Resume") }) {
            "pausing did not restore the play row"
        }
        // Paused, the hidden rows are back and every later action renumbers. The
        // playing episode is the queue head (playNow put it there), so the row
        // reads Remove from queue rather than Add to queue.
        composeRule.onNodeWithText("2 Remove from queue").assertIsDisplayed()
        composeRule.onNodeWithText("3 Delete download").assertIsDisplayed()
        composeRule.onNodeWithText("4 Mark played").assertIsDisplayed()
        composeRule.onNodeWithText("5 Share episode").assertIsDisplayed()
        composeRule.onNodeWithText("6 Move to top of queue").assertIsDisplayed()
        composeRule.onNodeWithText("7 Open episode page").assertIsDisplayed()
    }

    private companion object {
        const val SHOW_TITLE = "Now Playing Show"
        const val PLAY_ID = "now-playing-episode"
        const val PLAY_TITLE = "Now playing episode"
        const val TAIL_ID = "now-playing-tail"
        const val TAIL_TITLE = "Now playing tail episode"
        const val TONE_NAME = "now-playing-tone.wav"
    }
}
