package com.crowleysimon.podcasts

import android.content.Context
import android.net.Uri
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.settings.ThemeMode
import com.crowleysimon.podcasts.testing.PlaybackServiceRule
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.pressDownUntilRowDisplayed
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
import kotlinx.coroutines.flow.first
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
 * Tier 5 for a media app: the same real Hilt graph, real Room and real service
 * as `PlaybackSmokeTest`, aimed at the *behaviour* of the media service rather
 * than at the Chrome/car plumbing that file already covers.
 *
 * The harness is the same one the app uses in production with three seams
 * swapped, all of them test-owned rather than production forks:
 * `PlaybackServiceRule` gives ExoPlayer a test playback looper so its threads
 * can be pumped deterministically, `testMp3CodecConfig` supplies a decodable
 * codec, and `writeSilenceWav` generates the media, so no test races real audio
 * or a real network. Everything else — the `MediaLibrarySession`, the
 * `QueueSynchronizer`, the `PlaybackStateWriter`, the Room queue — is the real
 * thing.
 *
 * `pumpUntil` is a poll on a predicate with a deadline, never a fixed settle
 * before an assertion, so these tests are as fast as the condition allows and do
 * not flake under suite load.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class PlaybackServiceBehaviourTest {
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

    @Inject
    lateinit var downloads: DownloadRepository

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var log: DiagnosticLog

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
            // 60 s of real audio, but *declared* as far longer in Room. The
            // "mark played near the end" rule reads `durationSeconds` from the
            // database, not the file, so a long declared duration keeps playback
            // away from PLAYED_EDGE_MS for the whole test without needing a tone
            // long enough to trigger Media3's stuck-buffering watchdog — at
            // 30 minutes the harness reports "player stuck buffering" and the
            // resume looks like a playback failure.
            val long = writeSilenceWav(context, LONG_NAME, seconds = TONE_SECONDS)
            database.podcastDao().upsertEpisodes(
                listOf(
                    episode(
                        EPISODE_ID,
                        EPISODE_TITLE,
                        podcastId,
                        long,
                        publishedAt = 1_000L,
                        durationSeconds = DECLARED_SECONDS,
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
        playbackScope.cancel()
        playbackRule.releaseConnection(connection)
    }

    private fun episode(
        id: String,
        title: String,
        podcastId: String,
        file: File?,
        durationSeconds: Long?,
        publishedAt: Long = 1_000,
        playbackPositionMs: Long = 0,
        played: Boolean = false,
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
        durationSeconds = durationSeconds,
        publishedAt = publishedAt,
        imageUrl = null,
        seasonNumber = null,
        episodeNumber = null,
        chaptersUrl = null,
        played = played,
        playedAt = null,
        playbackPositionMs = playbackPositionMs,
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

    /**
     * Deliberately does not wait for idle afterwards. The service's work is
     * coroutines that suspend on `Dispatchers.Main` while the player runs on the
     * test playback looper, so the only thing that can advance them together is
     * `pumpUntil`, which drives both. `waitForIdle` here would sit on the very
     * looper those coroutines need, which is a deadlock rather than a slow test.
     */
    private fun press(keyCode: Int) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode) }
    }

    private fun positionMs(): Long =
        playbackRule.withController(connection) { it.currentPosition } ?: 0L

    // ------------------------------------------------- start, pause, resume

    @Test
    fun okOnAHomeRowStartsTheRealServicePlaying() {
        startFromTheHomeList()

        check(playbackRule.pumpUntil(timeoutMs = 15_000) { isPlaying(EPISODE_ID) }) {
            "pressing OK on a home row did not start the service playing it"
        }
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { positionMs() > 0 }) {
            "the position did not advance, so nothing was really playing"
        }
        val diagnostics = log.read()
        assertTrue(
            "the playback service must record the started episode:\n$diagnostics",
            diagnostics.contains("PlaybackService starting episode=$EPISODE_ID"),
        )
        assertTrue(
            "the playback service must record the playing transition:\n$diagnostics",
            diagnostics.contains("PlaybackService isPlaying=true"),
        )

        // The same state is on screen, not just in the controller: the episode
        // screen's first row relabels itself to Pause from playerState.isPlaying.
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("1 Pause") },
        ) { "the episode screen never showed its Pause action while the service was playing" }
    }

    @Test
    fun pauseAndResumeDoNotMoveThePositionBackwards() {
        startFromTheHomeList()
        check(playbackRule.pumpUntil(timeoutMs = 15_000) { isPlaying(EPISODE_ID) }) {
            "the episode did not start playing"
        }
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { positionMs() > 1_000 }) {
            "playback did not pass one second"
        }

        press(KeyEvent.KEYCODE_CALL)
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { !connection.state.value.isPlaying }) {
            "the Call key did not pause"
        }
        val pausedAt = positionMs()
        playbackRule.settle(500)
        val afterSettling = positionMs()

        // A paused player's reported position converges on the instant of the
        // pause, so a few tens of milliseconds of settling is real behaviour and
        // not drift. The property under test is that it neither runs on nor jumps
        // back; half a second of slack is far below anything a real bug produces
        // and far above the interpolation error.
        assertTrue(
            "a paused player must not jump backwards; paused at $pausedAt, read $afterSettling",
            afterSettling >= pausedAt - POSITION_TOLERANCE_MS,
        )
        assertTrue(
            "a paused player must not run on; paused at $pausedAt, read $afterSettling",
            afterSettling <= pausedAt + POSITION_TOLERANCE_MS,
        )

        press(KeyEvent.KEYCODE_CALL)
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { connection.state.value.isPlaying }) {
            "the Call key did not resume; state=${connection.state.value}"
        }
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { positionMs() > afterSettling }) {
            "resumed playback did not continue forward from $afterSettling"
        }
        assertTrue(
            "resume must not jump back to the start, was at $pausedAt",
            positionMs() >= pausedAt,
        )
    }

    @Test
    fun theNowPlayingScreenReflectsTheRealPlayerPosition() {
        startFromTheHomeList()
        check(playbackRule.pumpUntil(timeoutMs = 15_000) { isPlaying(EPISODE_ID) }) {
            "the episode did not start playing"
        }
        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)

        // The screen's transport icon reflects the service's real state: Pause while
        // playing and Play while paused, from playerState.isPlaying.
        composeRule.waitUntilExactlyOneExists(hasContentDescription("Pause"), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_CALL)
        composeRule.waitUntilExactlyOneExists(hasContentDescription("Play"), timeoutMillis = 5_000)
        composeRule.onNodeWithTag("transport-toggle").assertIsDisplayed()
    }

    // ------------------------------------------------------------ skip amounts

    @Test
    fun skipForwardAndBackUseTheConfiguredAmountsAndKeepTheQueueTail() {
        // 45 s forward and 15 s back, values the Settings screen can actually
        // produce (SKIP_VALUES in SettingsViewModel), not the defaults.
        runBlocking {
            settings.setSkipForwardSeconds(45)
            settings.setSkipBackSeconds(15)
        }
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { runBlocking { settings.skipForwardSeconds.first() } == 45 }) {
            "the skip-forward setting did not persist"
        }

        // Start first, with the queue empty. Enqueuing the tail *before* starting
        // would make it the head of the queue and the service's current item, so
        // the home screen would open on the tail rather than the subject.
        startFromTheHomeList()
        check(playbackRule.pumpUntil(timeoutMs = 15_000) { isPlaying(EPISODE_ID) }) {
            "the episode did not start playing"
        }

        runBlocking {
            database.podcastDao().upsertEpisodes(
                listOf(
                    episode(
                        TAIL_ID,
                        TAIL_TITLE,
                        database.podcastDao().activePodcasts().first().id,
                        null,
                        // Older than the subject, so the subject stays first on the
                        // newest-first home list. Long declared duration so the
                        // tail can never be marked played and dropped.
                        publishedAt = 500L,
                        durationSeconds = DECLARED_SECONDS,
                    ),
                ),
            )
            // Enqueued after the row exists: the queue table's foreign key is real.
            queue.enqueue(TAIL_ID)
        }
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { mediaIds() == listOf(EPISODE_ID, TAIL_ID) }) {
            "the queued tail was not appended to the timeline, got ${mediaIds()}"
        }

        playbackRule.withController(connection) { it.pause() }
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { !connection.state.value.isPlaying }) {
            "playback did not pause at a known position"
        }

        press(KeyEvent.KEYCODE_POUND)
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                anyNodeWith("Now Playing") &&
                    anyNodeWith(EPISODE_TITLE) &&
                    anyNodeWith("+45 s", substring = true) &&
                    anyNodeWith("15 s", substring = true)
            },
        ) {
            "the player screen never opened"
        }
        val beforeForward = positionMs()
        composeRule.onNodeWithTag("transport-forward").performClick()
        check(playbackRule.pumpUntil(timeoutMs = 15_000) { positionMs() >= beforeForward + 45_000 }) {
            "skip forward did not move by the configured 45 s, from $beforeForward to ${positionMs()}"
        }
        assertTrue(
            "skip forward overshot the configured amount, from $beforeForward to ${positionMs()}",
            positionMs() <= beforeForward + 50_000,
        )

        val afterForward = positionMs()
        composeRule.onNodeWithTag("transport-back").performClick()
        check(playbackRule.pumpUntil(timeoutMs = 15_000) { positionMs() <= afterForward - 15_000 }) {
            "skip back did not move by the configured 15 s, from $afterForward to ${positionMs()}"
        }
        assertTrue(
            "skip back overshot the configured amount, from $afterForward to ${positionMs()}",
            positionMs() >= afterForward - 20_000,
        )

        assertEquals(
            "the queue tail must be untouched by a seek",
            listOf(EPISODE_ID, TAIL_ID),
            mediaIds(),
        )
        assertEquals(listOf(EPISODE_ID, TAIL_ID), queuedIds())
    }

    // ------------------------------------------- s7: variant completion rebuild

    @Test
    fun aCompletingDownloadRebuildsTheItemAtTheCurrentPosition() {
        // Played from one local file, then pointed at a second. A re-download
        // replacing an existing file is the same production branch as a download
        // completing over a stream — QueueSynchronizer's
        // rebuildCurrentItemIfUriChanged, keyed on the entry's URI changing — and
        // unlike the stream-to-file direction it can be driven entirely from
        // local files, since only https media is playable in this app.
        val original = writeSilenceWav(context, COMPLETED_NAME, seconds = TONE_SECONDS)
        runBlocking {
            database.podcastDao().upsertEpisodes(
                listOf(
                    episode(
                        EPISODE_ID,
                        EPISODE_TITLE,
                        database.podcastDao().activePodcasts().first().id,
                        original,
                        durationSeconds = 180L,
                    ),
                ),
            )
        }
        startFromTheHomeList()
        check(playbackRule.pumpUntil(timeoutMs = 15_000) { isPlaying(EPISODE_ID) }) {
            "the episode did not start playing"
        }
        // Let the position get somewhere first. A paused player cannot advance,
        // so this has to happen while it is still running.
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { positionMs() > 1_000 }) {
            "the position did not advance, so there is nothing to preserve"
        }
        playbackRule.withController(connection) { it.pause() }
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { !connection.state.value.isPlaying }) {
            "playback did not pause"
        }
        val beforePosition = positionMs()
        assertEquals(
            "the item must start on the first file for this test to mean anything",
            fileUri(original),
            currentUri()?.toString(),
        )

        // The download lands on a different file. The queue flow emits a new
        // entry whose URI is the new local file, and the item is rebuilt at the
        // current position rather than restarting from zero.
        val replacement = writeSilenceWav(context, REPLACEMENT_NAME, seconds = TONE_SECONDS)
        playbackScope.launch { downloads.markDownloaded(EPISODE_ID, replacement.absolutePath, replacement.length()) }

        check(playbackRule.pumpUntil(timeoutMs = 15_000) { currentUri()?.toString() == fileUri(replacement) }) {
            "the item was not rebuilt onto the new file, uri is ${currentUri()}"
        }
        assertTrue(
            "the rebuild must preserve the position, was $beforePosition, now ${positionMs()}",
            positionMs() >= beforePosition - POSITION_TOLERANCE_MS,
        )
        // A restart from zero would also satisfy "not much lower than before" if
        // the old position were small, so the discriminating half is asserted
        // too: the position must still be at the old one, not at the start.
        assertTrue(
            "the rebuild must not restart the item from zero, was $beforePosition, now ${positionMs()}",
            positionMs() > 0,
        )
        assertEquals(
            "the queue tail must not gain an item when the source is rebuilt",
            listOf(EPISODE_ID),
            mediaIds(),
        )
        assertEquals(
            "the DB must record the completed download",
            DownloadState.DOWNLOADED.name,
            runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.downloadState },
        )
        assertEquals(
            replacement.absolutePath,
            runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.downloadPath },
        )
    }

    // --------------------------------------------------------- tick / ANR path

    @Test
    fun aLongStalledTickDoesNotWedgeTheUi() {
        startFromTheHomeList()
        check(playbackRule.pumpUntil(timeoutMs = 15_000) { isPlaying(EPISODE_ID) }) {
            "the episode did not start playing"
        }
        val before = positionMs()

        // Pump well past the policy-tick (500 ms) and smart-download-tick (1 s)
        // intervals, i.e. drive the loop that a slow device or a long GC would
        // stretch. If a tick wedged the playback thread the service's coroutines
        // and the UI's own main-thread work would stop making progress.
        playbackRule.settle(3_000)

        check(playbackRule.pumpUntil(timeoutMs = 10_000) { positionMs() > before }) {
            "playback stopped advancing across a long tick window, stuck at $before"
        }
        assertEquals(Lifecycle.State.RESUMED, composeRule.activity.lifecycle.currentState)
        composeRule.onNodeWithText("1 Pause").assertIsDisplayed()

        // And the UI still responds to a key afterwards, which is what "not
        // wedged" has to mean from the user's side: Back returns to the home list
        // and playback is still going underneath it.
        press(KeyEvent.KEYCODE_BACK)
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("Podcasts") },
        ) { "Back did not return to the home list after the long tick window" }
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { connection.state.value.isPlaying }) {
            "playback stopped when the screen changed after the tick window"
        }
    }

    // ----------------------------------------- configuration change mid-playback

    @Test
    fun playbackSurvivesTheActivityBeingRecreated() {
        startFromTheHomeList()
        check(playbackRule.pumpUntil(timeoutMs = 15_000) { isPlaying(EPISODE_ID) }) {
            "the episode did not start playing"
        }
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { positionMs() > 500 }) {
            "playback did not get going before the recreate"
        }
        val before = positionMs()

        composeRule.activityRule.scenario.recreate()
        composeRule.waitForIdle()

        // A recreate rebuilds the whole Compose tree from a fresh Activity while
        // the service lives on in the real process. The back stack survives
        // recreation so the user stays on the episode screen, and if playback
        // were tied to the Activity the connection would be released and this
        // would stop.
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("1 Pause") },
        ) { "the episode screen was not restored after the recreate" }
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { isPlaying(EPISODE_ID) }) {
            "playback stopped across the configuration change, " +
                "state is ${connection.state.value}"
        }
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { positionMs() > before }) {
            "the position went backwards across the recreate, $before -> ${positionMs()}"
        }

        // Navigating back from the restored episode screen returns to the home
        // list, which still shows what is playing. Asserted through the tag,
        // not the title: the title is on both the mini-player and the home row,
        // so a text match would be ambiguous by construction.
        press(KeyEvent.KEYCODE_BACK)
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("Podcasts") },
        ) { "Back did not return to the home screen after the recreate" }
        composeRule.onNodeWithTag("mini-player-row").assertIsDisplayed()
    }

    @Test
    fun aThemeChangeMidPlaybackLeavesTheTransportAlone() {
        startFromTheHomeList()
        check(playbackRule.pumpUntil(timeoutMs = 15_000) { isPlaying(EPISODE_ID) }) {
            "the episode did not start playing"
        }
        // Back to the home list first: the mini-player is the persistent
        // playback chrome, so asserting on it is the point of the test.
        press(KeyEvent.KEYCODE_BACK)
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("Podcasts") },
        ) { "Back did not return to the home list" }
        val before = positionMs()

        runBlocking { settings.setThemeMode(ThemeMode.DARK) }

        check(playbackRule.pumpUntil(timeoutMs = 10_000) { positionMs() > before }) {
            "the theme change stopped playback, $before -> ${positionMs()}"
        }
        assertTrue("playback should still be running", connection.state.value.isPlaying)
        composeRule.onNodeWithTag("mini-player-row").assertIsDisplayed()
    }

    // ---------------------------------------------------------------- helpers

    /**
     * The whole UI path, not a coordinator call: focus the first row with the
     * D-pad and confirm it with OK, so the service is started by the same key a
     * user would press.
     */
    private fun startFromTheHomeList() {
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith(EPISODE_TITLE) }) {
            "the seeded episode never appeared on the home list; tree=\n" +
                runCatching { composeRule.onRoot().printToString() }.getOrDefault("<none>")
        }
        // (The tree is in the failure message on purpose: when the home list does
        // not show the subject, the question is always "what was it showing
        // instead", and the semantics tree answers that without a second run.)
        // Walk the cursor onto the subject row before confirming it. The home list
        // is newest-first, so a test that seeds a newer tail episode would
        // otherwise have OK open the wrong one — and a test with no tail is
        // already on row one, where the walk does nothing.
        composeRule.pressDownUntilRowDisplayed(EPISODE_TITLE, maxPresses = MAX_HOME_PRESSES)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("1 Play/Resume") }) {
            "the episode screen never opened from the home list"
        }
        // The episode screen's first row is the play action, so OK again starts it.
        press(KeyEvent.KEYCODE_DPAD_CENTER)
    }

    private fun isPlaying(id: String): Boolean =
        connection.state.value.currentEpisodeId == id && connection.state.value.isPlaying

    /**
     * Whether any node with this text is in the semantics tree, without throwing
     * when there is none. These probes run from the pump loop, not from a
     * `waitUntil`, so a bare `onAllNodes` would raise on every poll until the
     * screen caught up rather than simply reporting "not yet".
     */
    private fun anyNodeWith(text: String, substring: Boolean = false): Boolean = runCatching {
        composeRule.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)

    private fun mediaIds(): List<String> = playbackRule.withController(connection) { controller ->
        (0 until controller.mediaItemCount).map { controller.getMediaItemAt(it).mediaId }
    } ?: emptyList()

    private fun currentUri() = playbackRule.withController(connection) {
        it.currentMediaItem?.localConfiguration?.uri
    }

    /**
     * The URI the player will hold for a downloaded file, built the way
     * `PlaybackMediaItems.forEntry` builds it. Compared against that rather than
     * `File.toURI()`, which is a `file:` URI with no authority and therefore
     * never string-equals the `file://…` form Media3 actually stores.
     */
    private fun fileUri(file: File): String = Uri.fromFile(file).toString()

    private fun queuedIds(): List<String> = runBlocking { queue.queueEntries().map { it.episodeId } }

    private companion object {
        const val SHOW_TITLE = "Service Behaviour Show"
        const val EPISODE_ID = "service-episode"
        const val EPISODE_TITLE = "Service behaviour episode"
        const val TAIL_ID = "service-tail-episode"
        const val TAIL_TITLE = "Service behaviour tail episode"
        const val LONG_NAME = "service-behaviour-tone.wav"
        const val COMPLETED_NAME = "service-behaviour-completed.wav"
        const val REPLACEMENT_NAME = "service-behaviour-replacement.wav"
        /** Seconds of decodable audio written to the tone file. */
        const val TONE_SECONDS = 60

        /** The duration the episode *claims* in Room, far beyond the tone. */
        const val DECLARED_SECONDS = 1_800L
        const val POSITION_TOLERANCE_MS = 500L
        const val MAX_HOME_PRESSES = 8
    }
}
