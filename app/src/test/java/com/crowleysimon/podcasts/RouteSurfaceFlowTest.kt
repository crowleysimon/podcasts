package com.crowleysimon.podcasts

import android.content.Context
import android.view.KeyEvent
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
import com.crowleysimon.podcasts.testing.robots.RouteSurfaceFlowRobot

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
    val robot = RouteSurfaceFlowRobot()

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
        robot.runOnActivity { dispatchKey(keyCode) }
    }

    /** Whether any node with this text is in the tree, without throwing if none. */
    private fun anyNodeWith(text: String): Boolean = runCatching {
        (robot.textCount(text) > 0)
    }.getOrDefault(false)

    private fun back() = press(KeyEvent.KEYCODE_BACK)

    private fun more() = press(KeyEvent.KEYCODE_STAR)

    private fun openMore() {
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
        more()
        robot.awaitExactText("More", timeoutMillis = 5_000)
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
        robot.assertTextDisplayed("$number $label", substring = true)
        press(KeyEvent.KEYCODE_0 + number)
        // The numbered label is unique to the More screen, so once it is gone the
        // destination has taken over. Without this, the next assertion could be
        // reading the More screen's own row and pass without navigating.
        robot.awaitAbsentText("$number $label", substring = true, timeoutMillis = 5_000,)
    }

    private fun openEpisode() {
        waitForHomeRow(EPISODE_TITLE)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.awaitExactText("1 Play/Resume", timeoutMillis = 5_000)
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
                runCatching { robot.rootSemanticsTree() }.getOrDefault("<none>")
        }
        robot.pressDownUntilRowDisplayed(title, maxPresses = MAX_HOME_PRESSES)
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
        robot.awaitExactText(IN_PROGRESS_TITLE, timeoutMillis = 5_000)
        robot.assertTextSelected("In progress")
        robot.assertTextNotSelected("New releases")
        // The In progress tab lists only the started episode, which is what makes
        // the two tabs mean different things.
        robot.assertTextAbsent(EPISODE_TITLE)

        press(KeyEvent.KEYCODE_DPAD_RIGHT)

        robot.assertTextSelected("New releases")
        robot.assertTextNotSelected("In progress")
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

        robot.assertTextDisplayed("3 episodes", substring = true)
        robot.assertTextDisplayed(EPISODE_TITLE, substring = true)
        robot.assertTextDisplayed("Queue row one")
        robot.assertTextDisplayed("Queue row two")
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
        robot.awaitExactText("Now playing: $EPISODE_TITLE", timeoutMillis = 10_000,)

        // Star on a focused row carries that row's id into Queue options, which is
        // the whole reason the screen's key override exists.
        more()
        robot.awaitExactText("Queue options", timeoutMillis = 5_000)
        // The per-row actions are the evidence the override carried the id: this
        // screen falls back to Clear/Mark-all when it has no episode, and shows
        // these six only when it does.
        robot.assertTextDisplayed("1 Play next")
        robot.assertTextDisplayed("2 Move up")
        robot.assertTextDisplayed("3 Move down")
        robot.assertTextDisplayed("4 Remove")
        robot.assertTextDisplayed("5 Add to top")
        robot.assertTextDisplayed("6 Open episode")

        // Remove is the assertion that matters: it must remove the row the
        // options screen was opened on, in the persisted queue.
        robot.clickText("4 Remove")
        back()
        robot.waitUntil(timeoutMillis = 5_000) {
            // The condition reads Room, not a node, so it does not pump the looper;
            // neither the "4 Remove" click nor back() idles afterwards. Keep the pump.
            robot.waitForIdle()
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
        robot.awaitExactText("Now playing: $EPISODE_TITLE", timeoutMillis = 5_000)
        // The clear row has no episode to pass, so the screen must still work.
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        more()
        robot.awaitExactText("Queue options", timeoutMillis = 5_000)
        robot.assertTextDisplayed("1 Clear queue")
        robot.assertTextDisplayed("2 Mark all played and clear")
        robot.assertTextAbsent("1 Play next")
    }

    // ------------------------------------------------ show, show more, filters

    @Test
    fun theShowScreenOpensFromSubscriptionsAndItsFilterCycles() {
        openMoreRow(3, "Subscriptions")
        robot.awaitExactText(SHOW_TITLE, timeoutMillis = 5_000)
        robot.clickText(SHOW_TITLE)

        robot.awaitExactText("Filter: All", timeoutMillis = 5_000)
        robot.assertTextDisplayed(EPISODE_TITLE, substring = true)
        robot.assertTextDisplayed("1 episode", substring = true)

        // The filter sits above the list, so Up from row one reaches it: the
        // documented exception to list wrap. Right cycles it, and each step must
        // show its own label rather than staying on All.
        press(KeyEvent.KEYCODE_DPAD_UP)
        robot.assertTextDisplayed("Filter: All")
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        robot.awaitExactText("Filter: Unplayed", timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.awaitExactText("Filter: Downloaded", timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.awaitExactText("Filter: All", timeoutMillis = 5_000)
    }

    @Test
    fun showMoreOffersItsActionsAndTogglesNotifyInRoom() {
        openMoreRow(3, "Subscriptions")
        robot.awaitExactText(SHOW_TITLE, timeoutMillis = 5_000)
        robot.clickText(SHOW_TITLE)
        waitForHomeRow(EPISODE_TITLE)

        more()
        robot.awaitExactText("Show options", timeoutMillis = 5_000)
        // ScreenHeader renders the subtitle with two leading spaces, hence substring.
        robot.assertTextDisplayed(SHOW_TITLE, substring = true)
        robot.assertTextDisplayed("1 Refresh this show")
        robot.assertTextDisplayed("3 Notify new episodes: On")
        robot.assertTextDisplayed("7 Unsubscribe")

        val before = runBlocking { podcasts.getPodcast(podcastId)!!.notifyNewEpisodes }
        robot.clickText("3 Notify new episodes: On")
        robot.waitUntil(timeoutMillis = 5_000) {
            // Room read of the persisted notify flag; the options-row click does not pump.
            robot.waitForIdle()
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

        robot.assertTextDisplayed("1 Play/Resume")
        robot.assertTextDisplayed("2 Add to queue")
        // The subject is seeded as downloaded, so its row offers the delete.
        robot.assertTextDisplayed("3 Delete download")
        robot.assertTextDisplayed("4 Mark played")

        robot.clickText("4 Mark played")

        robot.waitUntil(timeoutMillis = 5_000) {
            // Room read of the played flag; the row click does not pump after injecting.
            robot.waitForIdle()
            runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.played == true }
        }
        // The Room write can land before the row recomposes, so order the label
        // assertion against the UI itself rather than the store.
        robot.awaitExactText("4 Mark unplayed", timeoutMillis = 5_000)
        robot.assertTextDisplayed("4 Mark unplayed")
    }

    @Test
    fun chaptersAreListedOnTheEpisodeScreenFromTheRealChapterRows() {
        openEpisode()
        // Chapters are appended after the action rows, so Down reaches them.
        robot.pressDownUntilRowDisplayed("1. Opening")

        // Chapters sit under the show-notes section header, which is uppercased.
        robot.assertTextDisplayed("SHOW NOTES")
        robot.assertTextDisplayed("1. Opening")
        robot.assertTextDisplayed("2. Middle")
        robot.assertTextDisplayed("3. Closing")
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
        robot.pressDownUntilRowDisplayed("7 Links (1)")

        robot.clickText("7 Links (1)")
        robot.awaitExactText("Deep link", timeoutMillis = 5_000)
        // The header subtitle is the plural "1 found", with the two leading
        // spaces ScreenHeader always adds.
        robot.assertTextDisplayed("1 found", substring = true)
        robot.assertTextDisplayed("https://example.com/deep", substring = true)

        robot.clickText("Deep link")
        robot.waitForIdle()
        assertEquals(
            "the link must open in the system browser, not in-app",
            "https://example.com/deep",
            robot.nextStartedIntent()?.data?.toString(),
        )
    }

    // --------------------------------------- now playing, more, sleep, speed

    @Test
    fun theEmptyNowPlayingScreenIsReachableAndSaysSo() {
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_POUND)
        robot.awaitExactText("Now Playing", timeoutMillis = 5_000)
        robot.assertTextDisplayed("Nothing is playing")
        back()
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
    }

    @Test
    fun theNowPlayingPillarsOpenTheSpeedAndSleepPickers() {
        startPlaybackFromTheEpisodeScreen()

        robot.pressDownUntilRowDisplayed("Speed: 1.0×")
        robot.clickText("Speed: 1.0×")
        robot.awaitExactText("Playback speed", timeoutMillis = 5_000)
        robot.assertTextDisplayed("0.9×")
        robot.assertTextDisplayed("1.0×")
        back()
        robot.awaitExactText("Now Playing", timeoutMillis = 5_000)

        robot.pressDownUntilRowDisplayed("Sleep: Off")
        robot.clickText("Sleep: Off")
        robot.awaitExactText("Sleep timer", timeoutMillis = 5_000)
        robot.assertTextDisplayed("Current: Off", substring = true)
        robot.assertTextDisplayed("5 min")
        // The active preset is marked, which is the only way to tell it apart.
        robot.assertDescribedTextDisplayed("Off", "Selected")
        robot.assertTextDisplayed("End of episode")
    }

    @Test
    fun theSpeedPickerPersistsTheChosenSpeed() {
        startPlaybackFromTheEpisodeScreen()

        robot.pressDownUntilRowDisplayed("Speed: 1.0×")
        robot.clickText("Speed: 1.0×")
        robot.awaitExactText("Playback speed", timeoutMillis = 5_000)

        robot.clickText("1.5×")

        robot.waitUntil(timeoutMillis = 5_000) {
            // Room read of the per-episode speed override; the picker click does not pump.
            robot.waitForIdle()
            runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.speedOverride } == 1.5f
        }
        assertEquals(
            "choosing a speed must write the episode's override to Room",
            1.5f,
            runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.speedOverride },
        )
        robot.awaitExactText("Speed: 1.5×", timeoutMillis = 5_000)
    }

    @Test
    fun theNowPlayingMoreScreenOffersItsActionsAndReturns() {
        startPlaybackFromTheEpisodeScreen()

        more()
        robot.awaitExactText("Episode options", timeoutMillis = 5_000)
        robot.assertTextDisplayed(EPISODE_TITLE, substring = true)
        robot.assertTextDisplayed("1 Mark played")
        robot.assertTextDisplayed("2 Share episode")
        robot.assertTextDisplayed("3 Open episode page")

        back()
        robot.awaitExactText("Now Playing", timeoutMillis = 5_000)
        robot.assertTextAbsent("Episode options")
    }

    @Test
    fun theEpisodeOptionsGoToPodcastRowOpensTheShowScreen() {
        startPlaybackFromTheEpisodeScreen()

        more()
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("Episode options") }) {
            "Episode options did not open; tree=\n" +
                runCatching { robot.rootSemanticsTree() }.getOrDefault("<none>")
        }
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { anyNodeWith("4 Go to podcast") }) {
            "Episode options did not offer Go to podcast; tree=\n" +
                runCatching { robot.rootSemanticsTree() }.getOrDefault("<none>")
        }

        robot.clickText("4 Go to podcast")

        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                anyNodeWith(SHOW_TITLE) && anyNodeWith("Filter: All")
            },
        ) {
            "Go to podcast did not open the show screen; tree=\n" +
                runCatching { robot.rootSemanticsTree() }.getOrDefault("<none>")
        }
        assertTrue(
            "the episode options screen must close when opening the show",
            !anyNodeWith("Episode options"),
        )
    }

    @Test
    fun thePlayerRoutesToTheChaptersScreenForThePlayingEpisode() {
        startPlaybackFromTheEpisodeScreen()

        robot.awaitExactText("Chapters (3)", timeoutMillis = 5_000)
        robot.clickText("Chapters (3)")

        robot.awaitExactText("Opening", timeoutMillis = 5_000)
        robot.assertTextDisplayed("Podcasting 2.0", substring = true)
        robot.assertTextDisplayed("Middle")
        robot.assertTextDisplayed("0:30", substring = true)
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
        robot.awaitExactTextInput(timeoutMillis = 5_000)
        // The field takes focus on entry so the keypad can type, and OK from the
        // field runs the search.
        robot.assertTextDisplayed("Search: ", substring = true)
        robot.typeIntoTextField("route")
        press(KeyEvent.KEYCODE_DPAD_CENTER)

        robot.awaitExactText("Route Show", timeoutMillis = 5_000)
        robot.assertTextDisplayed("Route Author")
        robot.assertTextDisplayed("Tech", substring = true)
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
        robot.awaitExactTextInput(timeoutMillis = 5_000)
        robot.typeIntoTextField("route")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.awaitExactText("Route Show", timeoutMillis = 5_000)

        robot.clickText("Route Show")

        robot.awaitExactText("1 Subscribe", timeoutMillis = 5_000)
        robot.assertTextDisplayed("Preview")
        robot.assertTextDisplayed("2 Open website")
        robot.assertTextDisplayed("3 Share feed URL")
    }

    // --------------------------------------------- add url, downloads, more

    @Test
    fun addUrlRejectsANonHttpsFeedWithAVisibleReason() {
        openMoreRow(5, "Add by URL")
        robot.awaitExactText("URL: ", substring = true, timeoutMillis = 5_000)
        robot.assertTextDisplayed("URL: ", substring = true)

        robot.typeIntoTextField("http://insecure.example/feed")
        press(KeyEvent.KEYCODE_DPAD_CENTER)

        robot.awaitExactText("Only https feeds are supported", timeoutMillis = 5_000,)
        robot.assertTextDisplayed("Only https feeds are supported")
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
        robot.awaitExactText("Downloaded one", timeoutMillis = 5_000)
        robot.assertTextDisplayed("Downloaded one")
        assertEquals(
            DownloadState.DOWNLOADED.name,
            runBlocking { database.podcastDao().getEpisode("d1")?.downloadState },
        )

        more()
        robot.awaitExactText("Downloads options", timeoutMillis = 5_000)
        robot.assertTextDisplayed("1 Auto-cleanup played downloads: On")
        robot.assertTextDisplayed("2 Delete all downloads")

        back()
        robot.awaitExactText("Downloaded one", timeoutMillis = 5_000)
    }

    // ---------------------------------------------------------------- settings

    @Test
    fun theSettingsListIsReachableAndReachesTheLicenceScreens() {
        openMoreRow(8, "Settings")
        robot.awaitExactText("Theme: ", substring = true, timeoutMillis = 5_000)
        robot.assertTextDisplayed("Theme: ", substring = true)
        robot.assertTextDisplayed("Skip back: 10 s", substring = true)
        robot.assertTextDisplayed("Skip forward: 30 s", substring = true)
        // The licence row is the second from last in a long list, well below the
        // fold, so Down is the way to it — not a scroll gesture. Its label is the
        // full string, "Open source licences", not the short title.
        robot.pressDownUntilRowDisplayed("Open source licences", maxPresses = 30)
        robot.assertTextDisplayed("Open source licences", substring = true)

        robot.clickText("Open source licences", substring = true)
        robot.awaitExactText("libraries", substring = true, timeoutMillis = 5_000)
        // The first three rows are the shipped licence texts; every library row
        // below repeats one of those names as its own licence, so the text is not
        // unique and is asserted by count rather than by a single node.
        robot.assertApacheRowExists()
        assertEquals("one full-text row per shipped licence", 3, robot.textCount("Full text", substring = true))

        robot.clickFirstText("Apache License 2.0")
        robot.awaitExactText("TERMS AND CONDITIONS", substring = true, timeoutMillis = 5_000,)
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
        robot.awaitExactText("Theme: ", substring = true, timeoutMillis = 5_000)
        val label = themeLabel()
        val before = runBlocking { settings.themeMode.first() }
        robot.assertTextDisplayed(label)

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
        robot.awaitExactText("Theme: ${after.label}", substring = true, timeoutMillis = 5_000,)
        assertTrue(
            "the row's own label must change with the value",
            themeLabel() != label,
        )
    }

    private fun themeLabel(): String =
        robot.themeLabel()

    // ----------------------------------------------------------------- helpers

    /**
     * The player's own routes need something playing, so the subject is started
     * from the episode screen's real play action and waited for on the real
     * service. `#` then opens the player, so the route under test is the keypad
     * path a user takes rather than a coordinator call.
     */
    private fun startPlaybackFromTheEpisodeScreen() {
        openEpisode()
        robot.clickText("1 Play/Resume")
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == EPISODE_ID &&
                    connection.state.value.isPlaying
            },
        ) { "the play action did not reach the real service" }
        press(KeyEvent.KEYCODE_POUND)
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { anyNodeWith("Now Playing") }) {
            "the player did not open; tree=\n" +
                runCatching { robot.rootSemanticsTree() }.getOrDefault("<none>")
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
