package com.crowleysimon.podcasts

import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.printToString
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.network.PodcastSearchClient
import com.crowleysimon.podcasts.network.PodcastSearchResult
import com.crowleysimon.podcasts.testing.FakePodcastSearchClient
import com.crowleysimon.podcasts.testing.dispatchKey
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The global key map on the screens `KeyEventFlowTest` does not reach: `*`
 * is inert where no screen-contextual menu exists (GK-13) and `#`
 * opens/closes the player from every non-player screen (GK-14).
 *
 * Everything goes through the real `MainActivity` and its real
 * `Activity.dispatchKeyEvent` path; navigation is done with real keys except
 * where this class sets a screen up (Settings' long list is clicked into place
 * because the class is about the key under test, not about the route).
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class GlobalKeyScreensFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var queue: QueueRepository

    @Inject
    lateinit var searchClient: PodcastSearchClient

    private val fakeSearch get() = searchClient as FakePodcastSearchClient

    @Before
    fun setUp() {
        hiltRule.inject()
        fakeSearch.results = listOf(
            PodcastSearchResult(
                collectionId = 1,
                title = PREVIEW_TITLE,
                author = "Preview Author",
                feedUrl = "https://preview.example/feed",
                artworkUrl = null,
                trackCount = 4,
                genre = "Tech",
                country = "USA",
            ),
        )
        runBlocking {
            database.clearAllTables()
            val podcastId = podcasts.addPodcast(
                title = SHOW_TITLE,
                feedUrl = "https://example.com/feed.xml",
                siteUrl = "https://example.com",
                descriptionHtml = null,
                author = "Global Author",
                imageUrl = null,
            )
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = EPISODE_ID,
                        podcastId = podcastId,
                        guid = EPISODE_ID,
                        title = EPISODE_TITLE,
                        descriptionHtml = "<p>Global notes</p>",
                        link = "https://example.com/page",
                        audioUrl = "https://example.com/$EPISODE_ID.mp3",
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
            queue.enqueue(EPISODE_ID)
        }
    }

    private fun press(keyCode: Int) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode) }
        composeRule.waitForIdle()
    }

    private fun waitHome() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
    }

    private fun openMore() {
        waitHome()
        press(KeyEvent.KEYCODE_STAR)
        composeRule.waitUntilExactlyOneExists(hasText("1 Refresh now"), timeoutMillis = 5_000)
    }

    private fun openMoreRow(number: Int, label: String) {
        openMore()
        composeRule.onNodeWithText("$number $label", substring = true).assertIsDisplayed()
        press(KeyEvent.KEYCODE_0 + number)
        composeRule.waitUntilDoesNotExist(
            hasText("$number $label", substring = true),
            timeoutMillis = 5_000,
        )
    }

    private fun openEpisode() {
        waitHome()
        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntilExactlyOneExists(hasText("1 Play/Resume"), timeoutMillis = 5_000)
    }

    private fun openShow() {
        openMoreRow(3, "Subscriptions")
        composeRule.waitUntilExactlyOneExists(hasText(SHOW_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText(SHOW_TITLE).performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Filter: All"), timeoutMillis = 5_000)
    }

    /**
     * Settings' tail rows are reached the way `LicenceNotesFlowTest` reaches
     * them: Up wraps from Theme/Version straight to the bottom of the list, so
     * three Ups land on Stats and two on Licences regardless of how many rows
     * the settings list has today.
     */
    private fun openSettingsTailRow(ups: Int, destinationText: String) {
        openMoreRow(8, "Settings")
        composeRule.waitUntilExactlyOneExists(hasText("Theme: ", substring = true), timeoutMillis = 5_000)
        repeat(ups) { composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) } }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntilExactlyOneExists(hasText(destinationText, substring = true), timeoutMillis = 5_000)
    }

    /** Types a query into Search, runs it and leaves focus on the results list. */
    private fun searchAndFocusResults(query: String) {
        openMoreRow(9, "Search")
        composeRule.waitUntilExactlyOneExists(hasSetTextAction(), timeoutMillis = 5_000)
        composeRule.onNode(hasSetTextAction()).performTextInput(query)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        val tree = runCatching { composeRule.onRoot().printToString() }.getOrDefault("<none>")
        val found = runCatching {
            composeRule.waitUntil(timeoutMillis = 5_000) { anyNodeWith("IN YOUR SUBSCRIPTIONS") }
        }.isSuccess
        check(found) { "the search produced no local results for \"$query\"; tree=\n$tree" }
        // The field still owns focus (the local flow can emit after OK), so Down
        // moves into the list as it is documented to when items exist.
        press(KeyEvent.KEYCODE_DPAD_DOWN)
    }

    /** Whether any node with this text is in the tree, without throwing if none. */
    private fun anyNodeWith(text: String): Boolean = runCatching {
        composeRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }.getOrDefault(false)

    /**
     * "Nothing opened" has no convergence condition to wait for, so a short
     * settle is the right tool: it can only false-pass, never false-fail
     * (§13).
     */
    private fun settle() {
        Thread.sleep(300)
        composeRule.waitForIdle()
    }

    // ------------------------------------------------------------ GK-13: `*` inert

    @Test
    fun starOnMoreDoesNotOpenAnything() {
        openMore()

        press(KeyEvent.KEYCODE_STAR)
        settle()

        composeRule.onNodeWithText("1 Refresh now").assertIsDisplayed()
        composeRule.onNodeWithText("Now Playing").assertDoesNotExist()
    }

    @Test
    fun starOnStatsDoesNotOpenAnything() {
        openSettingsTailRow(ups = 3, destinationText = "No listening yet")

        press(KeyEvent.KEYCODE_STAR)
        settle()

        composeRule.onNodeWithText("No listening yet", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Now Playing").assertDoesNotExist()
    }

    @Test
    fun starOnLicencesDoesNotOpenAnything() {
        openSettingsTailRow(ups = 2, destinationText = "libraries")

        press(KeyEvent.KEYCODE_STAR)
        settle()

        composeRule.onNodeWithText("Open source licences").assertIsDisplayed()
        composeRule.onNodeWithText("Now Playing").assertDoesNotExist()
    }

    @Test
    fun starOnSearchWithResultsFocusedDoesNotOpenAnything() {
        searchAndFocusResults("global")

        press(KeyEvent.KEYCODE_STAR)
        settle()

        composeRule.onNodeWithText("Search: ", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("1 Refresh now").assertDoesNotExist()
    }

    @Test
    fun starOnPreviewDoesNotOpenAnything() {
        openMoreRow(9, "Search")
        composeRule.waitUntilExactlyOneExists(hasSetTextAction(), timeoutMillis = 5_000)
        composeRule.onNode(hasSetTextAction()).performTextInput("preview")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntilExactlyOneExists(hasText(PREVIEW_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText(PREVIEW_TITLE).performClick()
        composeRule.waitUntilExactlyOneExists(hasText("1 Subscribe"), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_STAR)
        settle()

        composeRule.onNodeWithText("1 Subscribe").assertIsDisplayed()
        composeRule.onNodeWithText("Now Playing").assertDoesNotExist()
    }

    @Test
    fun starOnAddUrlDoesNotOpenAnything() {
        openMoreRow(5, "Add by URL")
        composeRule.waitUntilExactlyOneExists(hasText("URL: ", substring = true), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_STAR)
        settle()

        composeRule.onNodeWithText("URL: ", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Now Playing").assertDoesNotExist()
    }

    // ------------------------------------------------------------ GK-14: `#` toggle

    @Test
    fun poundOpensAndClosesThePlayerFromMore() {
        openMore()

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("1 Refresh now"), timeoutMillis = 5_000)
    }

    @Test
    fun poundOpensAndClosesThePlayerFromShow() {
        openShow()

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Filter: All"), timeoutMillis = 5_000)
    }

    @Test
    fun poundOpensAndClosesThePlayerFromEpisode() {
        openEpisode()

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("1 Play/Resume"), timeoutMillis = 5_000)
    }

    @Test
    fun poundOpensAndClosesThePlayerFromQueue() {
        openMoreRow(2, "Queue")
        composeRule.waitUntilExactlyOneExists(hasText("Clear queue"), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Clear queue"), timeoutMillis = 5_000)
    }

    @Test
    fun poundOpensAndClosesThePlayerFromDownloads() {
        openMoreRow(4, "Downloads")
        composeRule.waitUntilExactlyOneExists(hasText("Storage:", substring = true), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Storage:", substring = true), timeoutMillis = 5_000)
    }

    @Test
    fun poundOpensAndClosesThePlayerFromSubscriptions() {
        openMoreRow(3, "Subscriptions")
        composeRule.waitUntilExactlyOneExists(hasText(SHOW_TITLE), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText(SHOW_TITLE), timeoutMillis = 5_000)
    }

    @Test
    fun poundOpensAndClosesThePlayerFromSearch() {
        searchAndFocusResults("global")

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Search: ", substring = true), timeoutMillis = 5_000)
    }

    @Test
    fun poundOpensAndClosesThePlayerFromSettings() {
        openMoreRow(8, "Settings")
        composeRule.waitUntilExactlyOneExists(hasText("Theme: ", substring = true), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Theme: ", substring = true), timeoutMillis = 5_000)
    }

    private companion object {
        const val SHOW_TITLE = "Global Key Show"
        const val EPISODE_ID = "global-key-episode"
        const val EPISODE_TITLE = "Global key episode"
        const val PREVIEW_TITLE = "Preview Key Show"
    }
}
