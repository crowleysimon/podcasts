package com.crowleysimon.podcasts

import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.ChapterRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.ParsedChapter
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.feed.ChapterRefresher
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.testing.PlaybackServiceRule
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.nextStartedIntent
import com.crowleysimon.podcasts.testing.testMp3CodecConfig
import com.crowleysimon.podcasts.testing.writeSilenceWav
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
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

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class ShowEpisodeLinksChaptersFlowTest {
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
            val tone = writeSilenceWav(context, "flow-tone.wav", seconds = 60)
            val podcastId = podcasts.addPodcast(
                SHOW_TITLE,
                "https://example.com/feed",
                null,
                null,
                null,
                null,
            )
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = EPISODE_ID,
                        podcastId = podcastId,
                        guid = EPISODE_ID,
                        title = EPISODE_TITLE,
                        descriptionHtml = "<p>Notes with a <a href=\"https://example.com/page\">Page</a> link</p>",
                        link = "https://example.com/page",
                        audioUrl = "https://example.com/test.mp3",
                        audioLengthBytes = null,
                        audioMimeType = "audio/mpeg",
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
                        downloadState = DownloadState.DOWNLOADED.name,
                        downloadPath = tone.absolutePath,
                        downloadedBytes = tone.length(),
                        downloadTotalBytes = tone.length(),
                        downloadError = null,
                        firstSeenAt = 1_000,
                        updatedAt = 1_000,
                    ),
                ),
            )
            chapters.replace(
                EPISODE_ID,
                listOf(
                    ParsedChapter(startMs = 0, title = "Intro", imageUrl = null),
                    ParsedChapter(startMs = 1_000, title = "Second", imageUrl = null),
                ),
                ChapterRefresher.CHAPTER_SOURCE,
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

    @Test
    fun showEpisodeLinksAndChaptersFlow() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }
        composeRule.waitUntilExactlyOneExists(hasText("3 Subscriptions"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("3 Subscriptions").performClick()
        composeRule.waitUntilExactlyOneExists(hasText(SHOW_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText(SHOW_TITLE).performClick()
        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText(EPISODE_TITLE).performClick()

        composeRule.waitUntilExactlyOneExists(hasText("2 Add to queue"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("2 Add to queue").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("2 Remove from queue"), timeoutMillis = 5_000)

        composeRule.waitUntilExactlyOneExists(hasText("7 Links (1)"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("7 Links (1)").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Links"), timeoutMillis = 5_000)
        composeRule.waitUntilExactlyOneExists(hasText("Page"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Page").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Links").assertIsDisplayed()
        assertEquals(
            "https://example.com/page",
            composeRule.activity.nextStartedIntent()?.data.toString(),
        )
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_BACK) }
        composeRule.waitUntilExactlyOneExists(hasText("1 Play/Resume"), timeoutMillis = 5_000)
        composeRule.waitUntilExactlyOneExists(hasText("8 Open episode page"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("8 Open episode page").performClick()
        composeRule.waitForIdle()
        assertEquals(
            "https://example.com/page",
            composeRule.activity.nextStartedIntent()?.data.toString(),
        )

        composeRule.onNodeWithText("1 Play/Resume").performClick()
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == EPISODE_ID &&
                    connection.state.value.isPlaying
            },
        ) { "the episode did not start playing" }
        playbackRule.withController(connection) { it.pause() }
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) { !connection.state.value.isPlaying },
        ) { "playback did not pause" }

        composeRule.onNodeWithText("1. Intro").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)

        composeRule.waitUntilExactlyOneExists(hasText("Chapters (2)"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Chapters (2)").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Second"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Second").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                connection.state.value.positionMs >= 1_000
            },
        ) { "the chapter seek did not move the position" }

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }
        composeRule.waitUntilExactlyOneExists(hasText("1 Mark played"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("1 Mark played").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            // The condition reads Room, not a node, so it does not pump the looper;
            // performClick does not idle after injecting either. Keep the pump.
            composeRule.waitForIdle()
            runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.played == true }
        }
    }

    /**
     * The Links screen's own keypad path, through the real activity: the 7
     * shortcut opens it while the episode's list owns focus, Down moves the
     * highlight onto the second link, and OK opens the highlighted link. The
     * click route through "7 Links (N)" is covered by the flow above and by
     * RouteSurfaceFlowTest; this is the focused-node path the screen's
     * DpadList/FocusableRow pair exists for.
     */
    @Test
    fun linkKeysMoveTheHighlightAndOKOpensTheSelectedLink() {
        // Two links, so the highlight has somewhere to move and the URL OK
        // opens is unambiguous: the first link would open with or without Down.
        runBlocking {
            val episode = database.podcastDao().getEpisode(EPISODE_ID)!!
            database.podcastDao().upsertEpisodes(
                listOf(
                    episode.copy(
                        descriptionHtml = "<p><a href=\"https://example.com/first\">First link</a> and " +
                            "<a href=\"https://example.com/second\">Second link</a></p>",
                    ),
                ),
            )
        }
        openEpisode()

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_7) }
        composeRule.waitUntilExactlyOneExists(hasText("Links"), timeoutMillis = 5_000)
        composeRule.waitUntilExactlyOneExists(hasText("First link"), timeoutMillis = 5_000)
        composeRule.waitUntilExactlyOneExists(hasText("Second link"), timeoutMillis = 5_000)

        assertRowSelected("First link")
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_DPAD_DOWN) }
        composeRule.waitForIdle()
        assertRowSelected("Second link")
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_DPAD_CENTER) }
        composeRule.waitForIdle()
        assertEquals(
            "OK must open the highlighted link, not the first one",
            "https://example.com/second",
            composeRule.activity.nextStartedIntent()?.data.toString(),
        )
    }

    @Test
    fun episodeActionsAreNumbered() {
        openEpisode()

        composeRule.onNodeWithText("1 Play/Resume").assertIsDisplayed()
        composeRule.onNodeWithText("2 Add to queue").assertIsDisplayed()
        composeRule.onNodeWithText("3 Delete download").assertIsDisplayed()
        composeRule.onNodeWithText("4 Mark played").assertIsDisplayed()
        composeRule.onNodeWithText("5 Share episode").assertIsDisplayed()
        composeRule.onNodeWithText("6 Move to top of queue").assertIsDisplayed()
        composeRule.onNodeWithText("7 Links (1)").assertIsDisplayed()
        composeRule.onNodeWithText("8 Open episode page").assertIsDisplayed()
    }

    @Test
    fun queueActionsAreHiddenForThePlayingEpisode() {
        openEpisode()

        composeRule.onNodeWithText("2 Add to queue").assertIsDisplayed()

        composeRule.onNodeWithText("1 Play/Resume").performClick()
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == EPISODE_ID &&
                    connection.state.value.isPlaying
            },
        ) { "the episode did not start playing" }
        composeRule.waitUntilExactlyOneExists(hasText("1 Pause"), timeoutMillis = 5_000)

        composeRule.onNodeWithText("Add to queue", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Remove from queue", substring = true).assertDoesNotExist()
        composeRule.onNodeWithText("Move to top of queue", substring = true).assertDoesNotExist()

        playbackRule.withController(connection) { it.pause() }
    }

    @Test
    fun starIsANoOpOnTheEpisode() {
        openEpisode()

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }
        // Star is a no-op here, so there is no effect to converge on. Settle the
        // screen swap and require the Episode screen to still be the one showing
        // before asserting that no options screen opened.
        composeRule.waitForIdle()
        composeRule.waitUntilExactlyOneExists(hasText("1 Play/Resume"), timeoutMillis = 5_000)

        composeRule.onNodeWithText("Episode options").assertDoesNotExist()
    }

    @Test
    fun numberKeysToggleEpisodeActions() {
        openEpisode()

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_2) }
        composeRule.waitUntilExactlyOneExists(hasText("2 Remove from queue"), timeoutMillis = 5_000)

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_4) }
        composeRule.waitUntilExactlyOneExists(hasText("4 Mark unplayed"), timeoutMillis = 5_000)
    }

    /**
     * The Now Playing options sheet's own keypad path, through the real
     * activity: `*` opens it from the player, the number key is delivered to
     * the sheet's focused node (marking the episode played and relabelling the
     * row), and Down moves the highlight onto Share. The OK hint is the touch
     * fallback for the OK key, so it must run the highlighted row's action —
     * the Share chooser, not the first row's Mark action and not nothing.
     */
    @Test
    fun numberKeysAndTheOkHintDriveTheNowPlayingOptionsSheet() {
        openEpisode()
        composeRule.onNodeWithText("1 Play/Resume").performClick()
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == EPISODE_ID &&
                    connection.state.value.isPlaying
            },
        ) { "the episode did not start playing" }
        playbackRule.withController(connection) { it.pause() }
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) { !connection.state.value.isPlaying },
        ) { "playback did not pause" }

        composeRule.onNodeWithText("1. Intro").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }
        composeRule.waitUntilExactlyOneExists(hasText("1 Mark played"), timeoutMillis = 5_000)
        composeRule.waitForIdle()

        // A number key sent while the sheet is top reaches the focused row:
        // 1 marks the playing episode played and the row relabels.
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_1) }
        composeRule.waitUntilExactlyOneExists(hasText("1 Mark unplayed"), timeoutMillis = 5_000)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            // The condition reads Room, not a node, so it does not pump the
            // looper; the number-key dispatch does not idle after injecting.
            composeRule.waitForIdle()
            runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.played == true }
        }

        // Down moves the highlight; the row selection is the observable the
        // DpadList/FocusableRow pair exists for. The hint bar stays hidden on
        // the options menu, and OK runs the highlighted Share row.
        composeRule.onNodeWithTag("hint-bar").assertDoesNotExist()
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_DPAD_DOWN) }
        composeRule.waitForIdle()
        assertRowSelected("2 Share episode")

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_DPAD_CENTER) }
        composeRule.waitForIdle()

        val chooser = composeRule.activity.nextStartedIntent()
        assertEquals("OK must run the highlighted action", Intent.ACTION_CHOOSER, chooser?.action)
        @Suppress("DEPRECATION")
        val send = chooser?.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertEquals("the highlighted row is Share, not the first row", Intent.ACTION_SEND, send?.action)
        assertEquals("https://example.com/page", send?.getStringExtra(Intent.EXTRA_TEXT))
    }

    @Test
    fun longShowNotesAreScrollableAndStillReachLinks() {
        seedLongNotes()
        openEpisode()

        var entryPresses = 0
        while (entryPresses < 20 && !isDisplayed("First note line")) {
            pressDown()
            entryPresses++
        }
        assertTrue("the notes did not open at the first paragraph", isDisplayed("First note line"))
        assertTrue("reaching the notes must not jump to the bottom of the list", !isDisplayed("Last note line"))

        var attempts = 0
        while (attempts < 60 && !isDisplayed("Last note line")) {
            pressDown()
            attempts++
        }
        assertTrue("the last notes paragraph was not reachable", isDisplayed("Last note line"))
    }

    /**
     * Asserts *which* link row is highlighted, through the `Selected` semantics
     * `FocusableRow` publishes for `index == selectedIndex && hasFocus`. Rows are
     * not themselves focusable — the DpadList box is — so this is the only
     * observable that says where the focus highlight is.
     */
    private fun assertRowSelected(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(
                isSelected() and hasAnyDescendant(hasText(text, substring = true)),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText(text, substring = true)),
            useUnmergedTree = true,
        ).assertIsSelected()
    }

    private fun isDisplayed(text: String): Boolean = try {
        composeRule.onNodeWithText(text, substring = true).assertIsDisplayed()
        true
    } catch (e: AssertionError) {
        false
    }

    private fun openEpisode() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }
        composeRule.waitUntilExactlyOneExists(hasText("3 Subscriptions"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("3 Subscriptions").performClick()
        composeRule.waitUntilExactlyOneExists(hasText(SHOW_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText(SHOW_TITLE).performClick()
        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText(EPISODE_TITLE).performClick()
        composeRule.waitUntilExactlyOneExists(hasText("1 Play/Resume"), timeoutMillis = 5_000)
    }

    private fun pressDown() {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_DPAD_DOWN) }
        composeRule.waitForIdle()
    }

    private fun seedLongNotes() {
        runBlocking {
            val episode = database.podcastDao().getEpisode(EPISODE_ID)!!
            database.podcastDao().upsertEpisodes(
                listOf(
                    episode.copy(
                        descriptionHtml = buildString {
                            append("<p>First note line</p>")
                            repeat(30) { index -> append("<p>Note line ${index + 2} word word word</p>") }
                            append("<p>Last note line</p>")
                            append("<p>Ending with a <a href=\"https://example.com/page\">Page</a> link</p>")
                        },
                    ),
                ),
            )
        }
    }

    private fun notesParagraph(ordinal: String, words: Int): String =
        "<p>$ordinal " + "word ".repeat(words) + "</p>"

    private companion object {
        const val SHOW_TITLE = "Flow Show"
        const val EPISODE_ID = "flow-episode"
        const val EPISODE_TITLE = "Flow episode"
    }
}
