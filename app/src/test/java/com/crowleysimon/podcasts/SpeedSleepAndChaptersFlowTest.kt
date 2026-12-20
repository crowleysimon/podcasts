package com.crowleysimon.podcasts

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.ChapterRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.ParsedChapter
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.feed.ChapterRefresher
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.SleepTimerPreset
import com.crowleysimon.podcasts.testing.PlaybackServiceRule
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.pressDownUntilRowDisplayed
import com.crowleysimon.podcasts.testing.testMp3CodecConfig
import com.crowleysimon.podcasts.testing.writeSilenceWav
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * End-to-end keypad flows against the real `PlaybackService`, Hilt graph, and
 * Room database for:
 * - Per-episode speed override in `SpeedPickerScreen` and `"Reset to default"`
 *   restoring the episode override to null and the service speed to 1.0x.
 * - `SleepPickerScreen` selecting `"End of episode"`, extending an active
 *   countdown via `"Extend +1 min"`, and turning the timer `"Off"`.
 * - `ChaptersScreen` driven via D-pad: Back returns without seeking, while OK
 *   on a highlighted chapter seeks the real player to that chapter's timestamp.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class SpeedSleepAndChaptersFlowTest {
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
    lateinit var chapters: ChapterRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var connection: PlaybackConnection

    @Inject
    lateinit var coordinator: PlaybackCoordinator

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
                title = SHOW_TITLE,
                feedUrl = "https://example.com/feed.xml",
                siteUrl = null,
                descriptionHtml = null,
                author = null,
                imageUrl = null,
            )
            val tone = writeSilenceWav(context, "speed-sleep-chapters.wav", seconds = 60)
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = EPISODE_ID,
                        podcastId = podcastId,
                        guid = EPISODE_ID,
                        title = EPISODE_TITLE,
                        descriptionHtml = null,
                        link = null,
                        audioUrl = "https://example.com/ep.mp3",
                        audioLengthBytes = null,
                        audioMimeType = "audio/mpeg",
                        durationSeconds = 60,
                        publishedAt = 2_000L,
                        imageUrl = null,
                        seasonNumber = null,
                        episodeNumber = null,
                        chaptersUrl = null,
                        played = false,
                        playedAt = null,
                        playbackPositionMs = 0L,
                        lastPlayedAt = null,
                        speedOverride = null,
                        downloadState = DownloadState.DOWNLOADED.name,
                        downloadPath = tone.absolutePath,
                        downloadedBytes = tone.length(),
                        downloadTotalBytes = tone.length(),
                        downloadError = null,
                        firstSeenAt = 2_000L,
                        updatedAt = 2_000L,
                    ),
                ),
            )
            chapters.replace(
                EPISODE_ID,
                listOf(
                    ParsedChapter(startMs = 0L, title = CHAPTER_ONE, imageUrl = null),
                    ParsedChapter(startMs = CHAPTER_TWO_MS, title = CHAPTER_TWO, imageUrl = null),
                ),
                ChapterRefresher.CHAPTER_SOURCE,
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

    private fun startPausedEpisode() {
        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == EPISODE_ID &&
                    connection.state.value.isPlaying
            },
        ) { "episode did not start playing; state=${connection.state.value}" }
        playbackRule.withController(connection) { controller ->
            controller.pause()
            controller.seekTo(0L)
        }
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                !connection.state.value.isPlaying && connection.state.value.positionMs < 1_000L
            },
        ) { "episode did not pause at start; state=${connection.state.value}" }
    }

    private fun press(keyCode: Int) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode) }
        composeRule.waitForIdle()
    }

    private fun pressBack() {
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun navDown() {
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
    }

    private fun navUp() {
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.waitForIdle()
    }

    private fun navCenter() {
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()
    }

    private fun anyNodeWith(text: String, substring: Boolean = false): Boolean =
        composeRule.onAllNodes(hasText(text, substring = substring))
            .fetchSemanticsNodes()
            .isNotEmpty()

    private fun openNowPlaying() {
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("Podcasts") }) {
            "Home did not render"
        }
        press(KeyEvent.KEYCODE_POUND)
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                anyNodeWith("Now Playing") && anyNodeWith(EPISODE_TITLE)
            },
        ) { "Now Playing did not open" }
    }

    private fun assertRowSelected(text: String) {
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                composeRule.onAllNodes(
                    isSelected() and hasAnyDescendant(hasText(text)),
                    useUnmergedTree = true,
                ).fetchSemanticsNodes().isNotEmpty()
            },
        ) { "row '$text' did not become selected" }
        composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText(text)),
            useUnmergedTree = true,
        ).assertIsSelected()
    }

    @Test
    fun speedPickerSetsOverrideAndResetToDefaultClearsItInRoomAndPlayer() {
        startPausedEpisode()
        openNowPlaying()

        // Now Playing starts on Transport; one Down reaches Speed.
        navDown()
        navCenter()
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("Playback speed") }) {
            "SpeedPickerScreen did not open"
        }

        // Select 1.5x (presets start at 1.0x selected; Down moves through 1.05, 1.1, 1.15, 1.2, 1.25, 1.5).
        composeRule.pressDownUntilRowDisplayed("1.5×")
        while (
            composeRule.onAllNodes(
                isSelected() and hasAnyDescendant(hasText("1.5×")),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().isEmpty()
        ) {
            navDown()
        }
        navCenter()

        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                kotlin.math.abs(connection.state.value.speed - 1.5f) < 0.01f &&
                    runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.speedOverride == 1.5f }
            },
        ) { "1.5x override did not apply to player and Room; state=${connection.state.value}" }
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("Now Playing") }) {
            "SpeedPickerScreen did not return to Now Playing"
        }

        // Re-open SpeedPickerScreen (Now Playing resets focus to Transport on re-entry).
        navDown()
        navCenter()
        val resetLabel = context.getString(R.string.speed_reset_default)
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("Playback speed") }) {
            "SpeedPickerScreen did not reopen"
        }
        composeRule.pressDownUntilRowDisplayed(resetLabel)
        while (
            composeRule.onAllNodes(
                isSelected() and hasAnyDescendant(hasText(resetLabel)),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().isEmpty()
        ) {
            navDown()
        }
        navCenter()

        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                kotlin.math.abs(connection.state.value.speed - 1.0f) < 0.01f &&
                    runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.speedOverride == null }
            },
        ) { "Reset to default did not clear override; state=${connection.state.value}" }
        assertNull(runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.speedOverride })
        assertEquals(1.0f, connection.state.value.speed, 0.01f)
    }

    @Test
    fun sleepPickerSupportsEndOfEpisodeExtendCountdownAndOffViaKeypad() {
        startPausedEpisode()
        openNowPlaying()

        // Transport -> Speed -> Sleep.
        navDown()
        navDown()
        navCenter()
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("Sleep timer") }) {
            "SleepPickerScreen did not open"
        }

        // Initially on "Off"; one Up lands on "End of episode".
        navUp()
        assertRowSelected(SleepTimerPreset.END_OF_EPISODE.label)
        navCenter()

        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                connection.state.value.sleepTimerPreset == SleepTimerPreset.END_OF_EPISODE &&
                    anyNodeWith("Now Playing")
            },
        ) { "End of episode preset did not apply; state=${connection.state.value}" }

        // Re-open SleepPickerScreen (Now Playing resets focus to Transport on re-entry)
        // and choose "5 min" to start a timed countdown.
        navDown()
        navDown()
        navCenter()
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("Sleep timer") }) {
            "SleepPickerScreen did not reopen for 5 min"
        }
        composeRule.pressDownUntilRowDisplayed(SleepTimerPreset.FIVE.label)
        while (
            composeRule.onAllNodes(
                isSelected() and hasAnyDescendant(hasText(SleepTimerPreset.FIVE.label)),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().isEmpty()
        ) {
            navDown()
        }
        navCenter()

        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                connection.state.value.sleepTimerPreset == SleepTimerPreset.FIVE &&
                    connection.state.value.sleepTimerRemainingMs != null &&
                    anyNodeWith("Now Playing")
            },
        ) { "5 min timer did not start; state=${connection.state.value}" }
        val beforeExtend = connection.state.value.sleepTimerRemainingMs!!

        // Re-open SleepPickerScreen while countdown is active: "Extend +1 min" must be available.
        navDown()
        navDown()
        navCenter()
        val extendOneLabel = context.getString(R.string.sleep_extend_one)
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("Sleep timer") }) {
            "SleepPickerScreen did not reopen for extend"
        }
        composeRule.pressDownUntilRowDisplayed(extendOneLabel)
        while (
            composeRule.onAllNodes(
                isSelected() and hasAnyDescendant(hasText(extendOneLabel)),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().isEmpty()
        ) {
            navDown()
        }
        navCenter()

        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                val after = connection.state.value.sleepTimerRemainingMs
                after != null && after > beforeExtend && anyNodeWith("Now Playing")
            },
        ) { "Extend +1 min did not increase remaining time; before=$beforeExtend state=${connection.state.value}" }
        assertTrue(connection.state.value.sleepTimerRemainingMs!! > beforeExtend)

        // Re-open SleepPickerScreen and select "Off" to cancel the timer.
        navDown()
        navDown()
        navCenter()
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("Sleep timer") }) {
            "SleepPickerScreen did not reopen for Off"
        }
        composeRule.pressDownUntilRowDisplayed(SleepTimerPreset.OFF.label)
        while (
            composeRule.onAllNodes(
                isSelected() and hasAnyDescendant(hasText(SleepTimerPreset.OFF.label)),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().isEmpty()
        ) {
            navDown()
        }
        navCenter()

        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                connection.state.value.sleepTimerPreset == SleepTimerPreset.OFF &&
                    connection.state.value.sleepTimerRemainingMs == null &&
                    anyNodeWith("Now Playing")
            },
        ) { "Off did not cancel sleep timer; state=${connection.state.value}" }
    }

    @Test
    fun chaptersScreenBackLeavesPositionUnchangedAndOkSeeksHighlightedChapter() {
        startPausedEpisode()
        openNowPlaying()

        // Navigate down Now Playing rows to "Chapters (2)" and open it via OK.
        composeRule.pressDownUntilRowDisplayed("Chapters (2)")
        while (
            composeRule.onAllNodes(
                isSelected() and hasAnyDescendant(hasText("Chapters (2)")),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().isEmpty()
        ) {
            navDown()
        }
        navCenter()

        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                anyNodeWith("Chapters") && anyNodeWith(CHAPTER_TWO)
            },
        ) { "ChaptersScreen did not open" }

        // Highlight chapter 2 with Down, then press Back: must NOT seek.
        navDown()
        assertRowSelected(CHAPTER_TWO)
        pressBack()
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("Now Playing") }) {
            "Back from ChaptersScreen did not return to Now Playing"
        }
        assertTrue(
            "Back from ChaptersScreen must not seek; pos=${connection.state.value.positionMs}",
            connection.state.value.positionMs < CHAPTER_TWO_MS,
        )

        // Re-open ChaptersScreen (Now Playing resets focus to Transport on re-entry),
        // highlight chapter 2, and press OK to seek.
        composeRule.pressDownUntilRowDisplayed("Chapters (2)")
        while (
            composeRule.onAllNodes(
                isSelected() and hasAnyDescendant(hasText("Chapters (2)")),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().isEmpty()
        ) {
            navDown()
        }
        navCenter()
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                anyNodeWith("Chapters") && anyNodeWith(CHAPTER_TWO)
            },
        ) { "ChaptersScreen did not reopen" }
        assertRowSelected(CHAPTER_TWO)
        navCenter()

        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                anyNodeWith("Now Playing") && connection.state.value.positionMs >= CHAPTER_TWO_MS
            },
        ) { "OK on chapter 2 did not seek; pos=${connection.state.value.positionMs}" }
    }

    private companion object {
        const val SHOW_TITLE = "Chaptered Show"
        const val EPISODE_ID = "ep-chapters-1"
        const val EPISODE_TITLE = "Deep Dive"
        const val CHAPTER_ONE = "Opening"
        const val CHAPTER_TWO = "Main Topic"
        const val CHAPTER_TWO_MS = 10_000L
    }
}
