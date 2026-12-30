package com.crowleysimon.podcasts

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.ChapterRepository
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.ParsedChapter
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.feed.ChapterRefresher
import com.crowleysimon.podcasts.network.PodcastSearchClient
import com.crowleysimon.podcasts.network.PodcastSearchResult
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.PlaybackServiceRule
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.nextStartedIntent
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
 * Every route in the app, reached through the real `MainActivity` and the real
 * key path, with rows seeded through the real DAOs.
 *
 * The point of this file is the *route surface* — that each screen is reachable
 * with the D-pad alone, says what it is, and that pressing the key documented in
 * its own hint bar produces the state it promises. A test that passes with the
 * screen rendering nothing is worthless here, so every navigation asserts the
 * destination's own text and, where one exists, a real consequence: a Room row,
 * a DataStore value, a queue order, a started Intent.
 *
 * The playback-dependent screens are covered in `PlaybackServiceBehaviourTest`,
 * which owns the test playback looper and the generated tone. What is left here
 * are the routes that need a player only to *have a subject*, and those go
 * through the episode screen's own play action.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class RouteSurfaceFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    // The Now Playing routes need a live session to have a subject. Same
    // harness as the tier-5 file — a test-owned playback looper and a decodable
    // codec — so these stay real-graph route tests rather than rendering tests
    // of a screen that can only ever show its empty state.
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
    lateinit var queue: QueueRepository

    @Inject
    lateinit var downloads: DownloadRepository

    @Inject
    lateinit var chapters: ChapterRepository

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var searchClient: PodcastSearchClient

    @Inject
    lateinit var connection: PlaybackConnection

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val playbackScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var podcastId: String = ""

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
            podcastId = podcasts.addPodcast(
                title = SHOW_TITLE,
                feedUrl = "https://example.com/feed.xml",
                siteUrl = "https://example.com",
                descriptionHtml = "<p>Show notes</p>",
                author = "Route Author",
                imageUrl = null,
            )
            val tone = writeSilenceWav(context, ROUTE_TONE, seconds = 60)
            val downloaded = EpisodeEntity(
                id = EPISODE_ID,
                podcastId = podcastId,
                guid = EPISODE_ID,
                title = EPISODE_TITLE,
                descriptionHtml = "<p>Show notes</p>",
                link = "https://example.com/page",
                audioUrl = "https://example.com/$EPISODE_ID.mp3",
                audioLengthBytes = null,
                audioMimeType = "audio/mpeg",
                // Long enough that the "mark played near the end" rule cannot
                // fire part-way through a test and drop the episode.
                durationSeconds = 1_800,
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
                downloadState = DownloadState.DOWNLOADED.name,
                downloadPath = tone.absolutePath,
                downloadedBytes = tone.length(),
                downloadTotalBytes = tone.length(),
                downloadError = null,
                firstSeenAt = 1_000,
                updatedAt = 1_000,
            )
            database.podcastDao().upsertEpisodes(listOf(downloaded))
            chapters.replace(
                EPISODE_ID,
                listOf(
                    ParsedChapter(startMs = 0, title = "Opening", imageUrl = null),
                    ParsedChapter(startMs = 30_000, title = "Middle", imageUrl = null),
                    ParsedChapter(startMs = 60_000, title = "Closing", imageUrl = null),
                ),
                ChapterRefresher.CHAPTER_SOURCE,
            )
        }
        playbackRule.withController(connection) { controller ->
            controller.stop()
            controller.clearMediaItems()
        }
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { connection.state.value.currentEpisodeId == null }) {
            "the playback timeline was not empty at the start of the test"
        }
    }

    @After
    fun tearDown() {
        playbackScope.cancel()
        playbackRule.releaseConnection(connection)
    }

    private suspend fun seedEpisode(
        id: String,
        title: String,
        publishedAt: Long,
        link: String? = "https://example.com/page",
        descriptionHtml: String = "<p>Show notes</p>",
    ) {
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = id,
                    podcastId = podcastId,
                    guid = id,
                    title = title,
                    descriptionHtml = descriptionHtml,
                    link = link,
                    audioUrl = "https://example.com/$id.mp3",
                    audioLengthBytes = null,
                    audioMimeType = null,
                    durationSeconds = 600,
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

    /**
     * Like the tier-5 file's `press`, this does not wait for idle afterwards: the
     * service's coroutines suspend on the main looper while the player runs on
     * the test playback looper, and only `pumpUntil` drives both at once.
     * `waitForIdle` would sit on the looper those coroutines need.
     */
    private fun press(keyCode: Int) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode) }
    }

    /** Whether any node with this text is in the tree, without throwing if none. */
    private fun anyNodeWith(text: String): Boolean = runCatching {
        composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)

    private fun back() = press(KeyEvent.KEYCODE_BACK)

    private fun more() = press(KeyEvent.KEYCODE_STAR)

    private fun openMore() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        more()
        composeRule.waitUntilExactlyOneExists(hasText("More"), timeoutMillis = 5_000)
    }

    /** A row on the More screen, entered by its number key as a keypad user would. */
    /**
     * Enter a More-screen row by its number key, as a keypad user would, and wait
     * for the destination. The wait is on the *numbered* row label, because that
     * is the text on the More screen itself; the destination then has to be
     * asserted separately, which is the point of the route test.
     */
    private fun openMoreRow(number: Int, label: String) {
        openMore()
        composeRule.onNodeWithText("$number $label", substring = true).assertIsDisplayed()
        press(KeyEvent.KEYCODE_0 + number)
        // The numbered label is unique to the More screen, so once it is gone the
        // destination has taken over. Without this, the next assertion could be
        // reading the More screen's own row and pass without navigating.
        composeRule.waitUntilDoesNotExist(
            hasText("$number $label", substring = true),
            timeoutMillis = 5_000,
        )
    }

    private fun openEpisode() {
        waitForHomeRow(EPISODE_TITLE)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntilExactlyOneExists(hasText("1 Play/Resume"), timeoutMillis = 5_000)
    }

    /**
     * The home list is newest-first, so a test that seeds a second, newer episode
     * opens on that one. Walking the cursor down is how a user reaches the row
     * they meant, and it is the only way to be sure which episode the rest of the
     * test is about.
     */
    private fun waitForHomeRow(title: String) {
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith(title) },
        ) {
            "the home list never showed $title; tree=\n" +
                runCatching { composeRule.onRoot().printToString() }.getOrDefault("<none>")
        }
        composeRule.pressDownUntilRowDisplayed(title, maxPresses = MAX_HOME_PRESSES)
    }

    // ------------------------------------------------------------------- home

    @Test
    fun theHomeTabsAreReachableAndEachListsItsOwnEpisodes() {
        runBlocking {
            seedEpisode(IN_PROGRESS_ID, IN_PROGRESS_TITLE, publishedAt = 500)
            val episode = database.podcastDao().getEpisode(IN_PROGRESS_ID)!!
            database.podcastDao().upsertEpisodes(
                listOf(episode.copy(playbackPositionMs = 90_000, lastPlayedAt = 5_000)),
            )
        }
        // A started episode makes In progress the default tab, so the app opens
        // there; Right is what reaches the other one.
        composeRule.waitUntilExactlyOneExists(hasText(IN_PROGRESS_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText("In progress").assertIsSelected()
        composeRule.onNodeWithText("New releases").assertIsNotSelected()
        // The In progress tab lists only the started episode, which is what makes
        // the two tabs mean different things.
        composeRule.onNodeWithText(EPISODE_TITLE).assertDoesNotExist()

        press(KeyEvent.KEYCODE_DPAD_RIGHT)

        composeRule.onNodeWithText("New releases").assertIsSelected()
        composeRule.onNodeWithText("In progress").assertIsNotSelected()
        waitForHomeRow(EPISODE_TITLE)
    }

    // ------------------------------------------------------ queue + queue more

    @Test
    fun theQueueScreenShowsItsRowsAndTheSubtitleCountsThem() {
        runBlocking {
            seedEpisode("q1", "Queue row one", publishedAt = 900)
            seedEpisode("q2", "Queue row two", publishedAt = 800)
            listOf(EPISODE_ID, "q1", "q2").forEach { queue.enqueue(it) }
        }
        openMoreRow(2, "Queue")

        composeRule.onNodeWithText("3 episodes", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText(EPISODE_TITLE, substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Queue row one").assertIsDisplayed()
        composeRule.onNodeWithText("Queue row two").assertIsDisplayed()
        assertEquals(
            "the screen must be showing the persisted order, not a local copy",
            listOf(EPISODE_ID, "q1", "q2"),
            runBlocking { queue.queueEntries().map { it.episodeId } },
        )
    }

    @Test
    fun queueMoreOnAFocusedRowOffersThatRowsActionsAndRemovesIt() {
        runBlocking { queue.enqueue(EPISODE_ID) }
        openMoreRow(2, "Queue")
        // The single queue row holds the cursor. It renders as the "Now playing"
        // row because the connection is live, which is also the label the
        // Queue options header repeats back — so matching it pins the cursor to
        // the row whose id the options screen must then act on.
        composeRule.waitUntilExactlyOneExists(
            hasText("Now playing: $EPISODE_TITLE"),
            timeoutMillis = 10_000,
        )

        // Star on a focused row carries that row's id into Queue options, which is
        // the whole reason the screen's key override exists.
        more()
        composeRule.waitUntilExactlyOneExists(hasText("Queue options"), timeoutMillis = 5_000)
        // The per-row actions are the evidence the override carried the id: this
        // screen falls back to Clear/Mark-all when it has no episode, and shows
        // these six only when it does.
        composeRule.onNodeWithText("1 Play next").assertIsDisplayed()
        composeRule.onNodeWithText("2 Move up").assertIsDisplayed()
        composeRule.onNodeWithText("3 Move down").assertIsDisplayed()
        composeRule.onNodeWithText("4 Remove").assertIsDisplayed()
        composeRule.onNodeWithText("5 Add to top").assertIsDisplayed()
        composeRule.onNodeWithText("6 Open episode").assertIsDisplayed()

        // Remove is the assertion that matters: it must remove the row the
        // options screen was opened on, in the persisted queue.
        composeRule.onNodeWithText("4 Remove").performClick()
        back()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            // The condition reads Room, not a node, so it does not pump the looper;
            // neither the "4 Remove" click nor back() idles afterwards. Keep the pump.
            composeRule.waitForIdle()
            runBlocking { queue.queueEntries().isEmpty() }
        }
        assertTrue(
            "the row the options screen was opened on must be the one removed",
            runBlocking { queue.queueEntries().isEmpty() },
        )
    }

    @Test
    fun queueMoreWithNoEpisodeSelectedFallsBackToTheWholeQueueActions() {
        runBlocking { queue.enqueue(EPISODE_ID) }
        openMoreRow(2, "Queue")
        composeRule.waitUntilExactlyOneExists(hasText("Now playing: $EPISODE_TITLE"), timeoutMillis = 5_000)
        // The clear row has no episode to pass, so the screen must still work.
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        more()
        composeRule.waitUntilExactlyOneExists(hasText("Queue options"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("1 Clear queue").assertIsDisplayed()
        composeRule.onNodeWithText("2 Mark all played and clear").assertIsDisplayed()
        composeRule.onNodeWithText("1 Play next").assertDoesNotExist()
    }

    // ------------------------------------------------ show, show more, filters

    @Test
    fun theShowScreenOpensFromSubscriptionsAndItsFilterCycles() {
        openMoreRow(3, "Subscriptions")
        composeRule.waitUntilExactlyOneExists(hasText(SHOW_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText(SHOW_TITLE).performClick()

        composeRule.waitUntilExactlyOneExists(hasText("Filter: All"), timeoutMillis = 5_000)
        composeRule.onNodeWithText(EPISODE_TITLE, substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("1 episode", substring = true).assertIsDisplayed()

        // The filter sits above the list, so Up from row one reaches it: the
        // documented exception to list wrap. Right cycles it, and each step must
        // show its own label rather than staying on All.
        press(KeyEvent.KEYCODE_DPAD_UP)
        composeRule.onNodeWithText("Filter: All").assertIsDisplayed()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        composeRule.waitUntilExactlyOneExists(hasText("Filter: Unplayed"), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntilExactlyOneExists(hasText("Filter: Downloaded"), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntilExactlyOneExists(hasText("Filter: All"), timeoutMillis = 5_000)
    }

    @Test
    fun showMoreOffersItsActionsAndTogglesNotifyInRoom() {
        openMoreRow(3, "Subscriptions")
        composeRule.waitUntilExactlyOneExists(hasText(SHOW_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText(SHOW_TITLE).performClick()
        waitForHomeRow(EPISODE_TITLE)

        more()
        composeRule.waitUntilExactlyOneExists(hasText("Show options"), timeoutMillis = 5_000)
        // ScreenHeader renders the subtitle with two leading spaces, hence substring.
        composeRule.onNodeWithText(SHOW_TITLE, substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("1 Refresh this show").assertIsDisplayed()
        composeRule.onNodeWithText("3 Notify new episodes: On").assertIsDisplayed()
        composeRule.onNodeWithText("7 Unsubscribe").assertIsDisplayed()

        val before = runBlocking { podcasts.getPodcast(podcastId)!!.notifyNewEpisodes }
        composeRule.onNodeWithText("3 Notify new episodes: On").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            // Room read of the persisted notify flag; the options-row click does not pump.
            composeRule.waitForIdle()
            runBlocking { podcasts.getPodcast(podcastId)!!.notifyNewEpisodes } != before
        }
        assertEquals(
            "the options row must flip the persisted flag",
            !before,
            runBlocking { podcasts.getPodcast(podcastId)!!.notifyNewEpisodes },
        )
    }

    // --------------------------------------------- episode, chapters, links

    @Test
    fun theEpisodeScreenListsItsActionsAndMarkPlayedReachesRoom() {
        openEpisode()

        composeRule.onNodeWithText("1 Play/Resume").assertIsDisplayed()
        composeRule.onNodeWithText("2 Add to queue").assertIsDisplayed()
        // The subject is seeded as downloaded, so its row offers the delete.
        composeRule.onNodeWithText("3 Delete download").assertIsDisplayed()
        composeRule.onNodeWithText("4 Mark played").assertIsDisplayed()

        composeRule.onNodeWithText("4 Mark played").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            // Room read of the played flag; the row click does not pump after injecting.
            composeRule.waitForIdle()
            runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.played == true }
        }
        // The Room write can land before the row recomposes, so order the label
        // assertion against the UI itself rather than the store.
        composeRule.waitUntilExactlyOneExists(hasText("4 Mark unplayed"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("4 Mark unplayed").assertIsDisplayed()
    }

    @Test
    fun chaptersAreListedOnTheEpisodeScreenFromTheRealChapterRows() {
        openEpisode()
        // Chapters are appended after the action rows, so Down reaches them.
        composeRule.pressDownUntilRowDisplayed("1. Opening")

        // Chapters sit under the show-notes section header, which is uppercased.
        composeRule.onAllNodesWithText("Show notes")[0].assertIsDisplayed()
        composeRule.onNodeWithText("1. Opening").assertIsDisplayed()
        composeRule.onNodeWithText("2. Middle").assertIsDisplayed()
        composeRule.onNodeWithText("3. Closing").assertIsDisplayed()
    }

    @Test
    fun theLinksScreenListsTheNotesLinksAndOpensTheBrowser() {
        // The subject episode gets a link in its notes, which is what puts a
        // Links row on its screen at all — a row it would not have otherwise.
        runBlocking {
            val subject = database.podcastDao().getEpisode(EPISODE_ID)!!
            database.podcastDao().upsertEpisodes(
                listOf(
                    subject.copy(
                        descriptionHtml = "<p>Notes</p>" +
                            "<p><a href=\"https://example.com/deep\">Deep link</a></p>",
                    ),
                ),
            )
        }
        openEpisode()
        // Actions are play, queue, delete download, mark, share, move to top,
        // then Links, so the Links row is the seventh.
        composeRule.pressDownUntilRowDisplayed("7 Links (1)")

        composeRule.onNodeWithText("7 Links (1)").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Deep link"), timeoutMillis = 5_000)
        // The header subtitle is the plural "1 found", with the two leading
        // spaces ScreenHeader always adds.
        composeRule.onNodeWithText("1 found", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("https://example.com/deep", substring = true).assertIsDisplayed()

        composeRule.onNodeWithText("Deep link").performClick()
        composeRule.waitForIdle()
        assertEquals(
            "the link must open in the system browser, not in-app",
            "https://example.com/deep",
            composeRule.activity.nextStartedIntent()?.data?.toString(),
        )
    }

    // --------------------------------------- now playing, more, sleep, speed

    @Test
    fun theEmptyNowPlayingScreenIsReachableAndSaysSo() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Nothing is playing").assertIsDisplayed()
        back()
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
    }

    @Test
    fun theNowPlayingPillarsOpenTheSpeedAndSleepPickers() {
        startPlaybackFromTheEpisodeScreen()

        composeRule.pressDownUntilRowDisplayed("Speed: 1.0×")
        composeRule.onNodeWithText("Speed: 1.0×").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Playback speed"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("0.9×").assertIsDisplayed()
        composeRule.onNodeWithText("1.0×").assertIsDisplayed()
        back()
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)

        composeRule.pressDownUntilRowDisplayed("Sleep: Off")
        composeRule.onNodeWithText("Sleep: Off").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Sleep timer"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Current: Off", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("5 min").assertIsDisplayed()
        // The active preset is marked, which is the only way to tell it apart.
        composeRule.onNode(hasText("Off") and hasContentDescription("Selected")).assertIsDisplayed()
        composeRule.onNodeWithText("End of episode").assertIsDisplayed()
    }

    @Test
    fun theSpeedPickerPersistsTheChosenSpeed() {
        startPlaybackFromTheEpisodeScreen()

        composeRule.pressDownUntilRowDisplayed("Speed: 1.0×")
        composeRule.onNodeWithText("Speed: 1.0×").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Playback speed"), timeoutMillis = 5_000)

        composeRule.onNodeWithText("1.5×").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            // Room read of the per-episode speed override; the picker click does not pump.
            composeRule.waitForIdle()
            runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.speedOverride } == 1.5f
        }
        assertEquals(
            "choosing a speed must write the episode's override to Room",
            1.5f,
            runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.speedOverride },
        )
        composeRule.waitUntilExactlyOneExists(hasText("Speed: 1.5×"), timeoutMillis = 5_000)
    }

    @Test
    fun theNowPlayingMoreScreenOffersItsActionsAndReturns() {
        startPlaybackFromTheEpisodeScreen()

        more()
        composeRule.waitUntilExactlyOneExists(hasText("Episode options"), timeoutMillis = 5_000)
        composeRule.onNodeWithText(EPISODE_TITLE, substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("1 Mark played").assertIsDisplayed()
        composeRule.onNodeWithText("2 Share episode").assertIsDisplayed()
        composeRule.onNodeWithText("3 Open episode page").assertIsDisplayed()

        back()
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Episode options").assertDoesNotExist()
    }

    @Test
    fun theEpisodeOptionsGoToPodcastRowOpensTheShowScreen() {
        startPlaybackFromTheEpisodeScreen()

        more()
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("Episode options") }) {
            "Episode options did not open; tree=\n" +
                runCatching { composeRule.onRoot().printToString() }.getOrDefault("<none>")
        }
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("4 Go to podcast") }) {
            "Episode options did not offer Go to podcast; tree=\n" +
                runCatching { composeRule.onRoot().printToString() }.getOrDefault("<none>")
        }

        composeRule.onNodeWithText("4 Go to podcast").performClick()

        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                anyNodeWith(SHOW_TITLE) && anyNodeWith("Filter: All")
            },
        ) {
            "Go to podcast did not open the show screen; tree=\n" +
                runCatching { composeRule.onRoot().printToString() }.getOrDefault("<none>")
        }
        assertTrue(
            "the episode options screen must close when opening the show",
            !anyNodeWith("Episode options"),
        )
    }

    @Test
    fun thePlayerRoutesToTheChaptersScreenForThePlayingEpisode() {
        startPlaybackFromTheEpisodeScreen()

        composeRule.waitUntilExactlyOneExists(hasText("Chapters (3)"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Chapters (3)").performClick()

        composeRule.waitUntilExactlyOneExists(hasText("Opening"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Podcasting 2.0", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Middle").assertIsDisplayed()
        composeRule.onNodeWithText("0:30", substring = true).assertIsDisplayed()
    }

    // ------------------------------------------------------------ search, preview

    @Test
    fun searchTakesTheFieldOnEntryAndOkRunsTheQuery() {
        (searchClient as com.crowleysimon.podcasts.testing.FakePodcastSearchClient).results =
            listOf(
                PodcastSearchResult(
                    collectionId = 1,
                    title = "Route Show",
                    author = "Route Author",
                    feedUrl = "https://route.example/feed",
                    artworkUrl = null,
                    trackCount = 4,
                    genre = "Tech",
                    country = "USA",
                ),
            )
        openMoreRow(9, "Search")
        composeRule.waitUntilExactlyOneExists(hasSetTextAction(), timeoutMillis = 5_000)
        // The field takes focus on entry so the keypad can type, and OK from the
        // field runs the search.
        composeRule.onNodeWithText("Search: ", substring = true).assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performTextInput("route")
        press(KeyEvent.KEYCODE_DPAD_CENTER)

        composeRule.waitUntilExactlyOneExists(hasText("Route Show"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Route Author").assertIsDisplayed()
        composeRule.onNodeWithText("Tech", substring = true).assertIsDisplayed()
    }

    @Test
    fun aSearchResultOpensThePreviewScreen() {
        (searchClient as com.crowleysimon.podcasts.testing.FakePodcastSearchClient).results =
            listOf(
                PodcastSearchResult(
                    collectionId = 1,
                    title = "Route Show",
                    author = "Route Author",
                    feedUrl = "https://route.example/feed",
                    artworkUrl = null,
                    trackCount = 4,
                    genre = "Tech",
                    country = "USA",
                ),
            )
        openMoreRow(9, "Search")
        composeRule.waitUntilExactlyOneExists(hasSetTextAction(), timeoutMillis = 5_000)
        composeRule.onNode(hasSetTextAction()).performTextInput("route")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntilExactlyOneExists(hasText("Route Show"), timeoutMillis = 5_000)

        composeRule.onNodeWithText("Route Show").performClick()

        composeRule.waitUntilExactlyOneExists(hasText("1 Subscribe"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Preview").assertIsDisplayed()
        composeRule.onNodeWithText("2 Open website").assertIsDisplayed()
        composeRule.onNodeWithText("3 Share feed URL").assertIsDisplayed()
    }

    // --------------------------------------------- add url, downloads, more

    @Test
    fun addUrlRejectsANonHttpsFeedWithAVisibleReason() {
        openMoreRow(5, "Add by URL")
        composeRule.waitUntilExactlyOneExists(hasText("URL: ", substring = true), timeoutMillis = 5_000)
        composeRule.onNodeWithText("URL: ", substring = true).assertIsDisplayed()

        composeRule.onNode(hasSetTextAction()).performTextInput("http://insecure.example/feed")
        press(KeyEvent.KEYCODE_DPAD_CENTER)

        composeRule.waitUntilExactlyOneExists(
            hasText("Only https feeds are supported"),
            timeoutMillis = 5_000,
        )
        composeRule.onNodeWithText("Only https feeds are supported").assertIsDisplayed()
        assertEquals(
            "a rejected URL must not be subscribed",
            null,
            runBlocking { podcasts.getPodcastByUrl("http://insecure.example/feed") },
        )
    }

    @Test
    fun theDownloadsScreenAndItsOptionsScreenAreBothReachable() {
        val file = File(context().filesDir, "downloads/route/d1.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(64))
        }
        runBlocking {
            seedEpisode("d1", "Downloaded one", publishedAt = 700)
            downloads.markDownloaded("d1", file.absolutePath, 64)
        }
        openMoreRow(4, "Downloads")
        composeRule.waitUntilExactlyOneExists(hasText("Downloaded one"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Downloaded one").assertIsDisplayed()
        assertEquals(
            DownloadState.DOWNLOADED.name,
            runBlocking { database.podcastDao().getEpisode("d1")?.downloadState },
        )

        more()
        composeRule.waitUntilExactlyOneExists(hasText("Downloads options"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("1 Auto-cleanup played downloads: On").assertIsDisplayed()
        composeRule.onNodeWithText("2 Delete all downloads").assertIsDisplayed()

        back()
        composeRule.waitUntilExactlyOneExists(hasText("Downloaded one"), timeoutMillis = 5_000)
    }

    // ---------------------------------------------------------------- settings

    @Test
    fun theSettingsListIsReachableAndReachesTheLicenceScreens() {
        openMoreRow(8, "Settings")
        composeRule.waitUntilExactlyOneExists(hasText("Theme: ", substring = true), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Theme: ", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Skip back: 10 s", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Skip forward: 30 s", substring = true).assertIsDisplayed()
        // The licence row is the second from last in a long list, well below the
        // fold, so Down is the way to it — not a scroll gesture. Its label is the
        // full string, "Open source licences", not the short title.
        composeRule.pressDownUntilRowDisplayed("Open source licences", maxPresses = 30)
        composeRule.onNodeWithText("Open source licences", substring = true).assertIsDisplayed()

        composeRule.onNodeWithText("Open source licences", substring = true).performClick()
        composeRule.waitUntilExactlyOneExists(hasText("libraries", substring = true), timeoutMillis = 5_000)
        // The first three rows are the shipped licence texts; every library row
        // below repeats one of those names as its own licence, so the text is not
        // unique and is asserted by count rather than by a single node.
        composeRule.onAllNodes(hasText("Apache License 2.0"))
            .fetchSemanticsNodes()
            .let { assertTrue("expected the Apache row, got $it", it.isNotEmpty()) }
        composeRule.onAllNodes(hasText("Full text", substring = true))
            .fetchSemanticsNodes()
            .let { assertEquals("one full-text row per shipped licence", 3, it.size) }

        composeRule.onAllNodes(hasText("Apache License 2.0"))[0].performClick()
        composeRule.waitUntilExactlyOneExists(
            hasText("TERMS AND CONDITIONS", substring = true),
            timeoutMillis = 5_000,
        )
    }

    /**
     * The Theme row is the first settings row and so holds the cursor on entry.
     * A focusable row publishes no `selected` semantics, so the cursor cannot be
     * observed directly — which makes the first row the only one whose position
     * is known, and therefore the only honest subject for a Left/Right test.
     */
    @Test
    fun adjustingTheFocusedSettingsRowPersistsThroughTheStore() {
        openMoreRow(8, "Settings")
        composeRule.waitUntilExactlyOneExists(hasText("Theme: ", substring = true), timeoutMillis = 5_000)
        val label = themeLabel()
        val before = runBlocking { settings.themeMode.first() }
        composeRule.onNodeWithText(label).assertIsDisplayed()

        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        // The write goes through DataStore, which is a separate coroutine from the
        // key handler; sample it once and it is still the old value. Poll instead.
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                runBlocking { settings.themeMode.first() } != before
            },
        ) { "Right on the focused settings row did not change the stored value" }

        val after = runBlocking { settings.themeMode.first() }
        assertTrue(
            "adjusting the focused settings row must write through to the store, $before -> $after",
            after != before,
        )
        composeRule.waitUntilExactlyOneExists(
            hasText("Theme: ${after.label}", substring = true),
            timeoutMillis = 5_000,
        )
        assertTrue(
            "the row's own label must change with the value",
            themeLabel() != label,
        )
    }

    private fun themeLabel(): String =
        composeRule.onNodeWithText("Theme: ", substring = true)
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .first()
            .text

    // ----------------------------------------------------------------- helpers

    /**
     * The player's own routes need something playing, so the subject is started
     * from the episode screen's real play action and waited for on the real
     * service. `#` then opens the player, so the route under test is the keypad
     * path a user takes rather than a coordinator call.
     */
    private fun startPlaybackFromTheEpisodeScreen() {
        openEpisode()
        composeRule.onNodeWithText("1 Play/Resume").performClick()
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == EPISODE_ID &&
                    connection.state.value.isPlaying
            },
        ) { "the play action did not reach the real service" }
        press(KeyEvent.KEYCODE_POUND)
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("Now Playing") }) {
            "the player did not open; tree=\n" +
                runCatching { composeRule.onRoot().printToString() }.getOrDefault("<none>")
        }
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith(EPISODE_TITLE) }) {
            "the player screen did not show the playing episode"
        }
    }

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    private companion object {
        const val SHOW_TITLE = "Route Surface Show"
        const val EPISODE_ID = "route-episode"
        const val EPISODE_TITLE = "Route surface episode"
        const val IN_PROGRESS_ID = "route-in-progress"
        const val IN_PROGRESS_TITLE = "Route surface in-progress episode"
        const val ROUTE_TONE = "route-surface-tone.wav"
        const val MAX_HOME_PRESSES = 8
    }
}
