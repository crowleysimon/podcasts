package com.crowleysimon.podcasts

import android.view.KeyEvent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.network.PodcastSearchClient
import com.crowleysimon.podcasts.network.PodcastSearchResult
import com.crowleysimon.podcasts.testing.FakePodcastSearchClient
import com.crowleysimon.podcasts.testing.MockPodcastNetworkRule
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.holdKeyEvents
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The text-entry screens' hardware contract: the IME gate on Search and AddUrl
 * (FC-6), keypad digits typing literally into both fields (FC-4), held OK
 * submitting exactly once on both fields (GK-20), and AddUrl's https preview /
 * already-subscribed rows at tier 4/5 (AU-2). FC-5 (the AddUrl gate itself)
 * was closed by `GlobalKeyMapFlowTest`.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class TextEntryGatesFlowTest {
    @get:Rule(order = -1)
    val network = MockPodcastNetworkRule()

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var searchClient: PodcastSearchClient

    private val fakeSearch get() = searchClient as FakePodcastSearchClient

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            database.clearAllTables()
            val podcastId = podcasts.addPodcast(
                SHOW_TITLE,
                "https://existing.example/feed",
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
                        descriptionHtml = null,
                        link = null,
                        audioUrl = "https://example.com/audio.mp3",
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
                        downloadState = "NONE",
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
    }

    private fun press(keyCode: Int) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode) }
        composeRule.waitForIdle()
    }

    /**
     * The real hold stream (`DOWN(0), DOWN(1), … UP`) through the activity, one
     * event per frame, as `KeyEventFlowTest` does.
     */
    private fun hold(keyCode: Int, repeats: Int) {
        for (event in holdKeyEvents(keyCode, repeats)) {
            composeRule.runOnUiThread { composeRule.activity.dispatchKeyEvent(event) }
            composeRule.waitForIdle()
        }
    }

    private fun openMoreRow(number: Int, label: String) {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_STAR)
        composeRule.waitUntilExactlyOneExists(hasText("$number $label", substring = true), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_0 + number)
        composeRule.waitForIdle()
    }

    private fun openAddUrl() {
        openMoreRow(5, "Add by URL")
        composeRule.waitUntilExactlyOneExists(hasText("URL: ", substring = true), timeoutMillis = 5_000)
    }

    private fun openSearch() {
        openMoreRow(9, "Search")
        composeRule.waitUntilExactlyOneExists(hasSetTextAction(), timeoutMillis = 5_000)
    }

    private fun type(text: String) {
        composeRule.onNode(hasSetTextAction()).performTextInput(text)
    }

    // ------------------------------------------- FC-6: the Search field gate

    @Test
    fun starAndPoundAreInertWhileTheSearchFieldIsFocused() {
        openSearch()

        press(KeyEvent.KEYCODE_STAR)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Search: ", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("1 Refresh now").assertDoesNotExist()

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Search: ", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Now Playing").assertDoesNotExist()
    }

    @Test
    fun poundWorksAgainOnceSearchResultsOwnFocus() {
        fakeSearch.results = emptyList()
        openSearch()
        type("intents")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntilExactlyOneExists(hasText("IN YOUR SUBSCRIPTIONS"), timeoutMillis = 5_000)
        // The field keeps focus when no iTunes results arrive, so Down moves to
        // the local result and re-enables the shortcuts.
        press(KeyEvent.KEYCODE_DPAD_DOWN)

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)
    }

    @Test
    fun downLeavesTheFieldAndRunsTheSearch() {
        fakeSearch.results = emptyList()
        openSearch()
        type("zzz nonsense")

        // While the field owns focus the bar promises Down, not OK: the IME
        // swallows the field's OK and Back only backspaces.
        composeRule.onNodeWithText("to search").assertIsDisplayed()

        // Down runs the live draft and hands focus to the empty-state row, so
        // the IME drops and the keypad can reach the results.
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.waitUntil(timeoutMillis = 5_000) { fakeSearch.calls == 1 }
        composeRule.waitUntilExactlyOneExists(
            hasText("No results for \"zzz nonsense\" — OK to search"),
            timeoutMillis = 5_000,
        )
        composeRule.onNodeWithTag("hint-bar").assertDoesNotExist()
        composeRule.onNodeWithText("Close").assertDoesNotExist()
        assertEquals("Down must run the search once", 1, fakeSearch.calls)

        // Hardware shortcuts are live again once the field is behind the row.
        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)
    }

    @Test
    fun downShowsSearchingWhileTheRequestIsInFlight() {
        fakeSearch.results = emptyList()
        fakeSearch.gate = CompletableDeferred()
        openSearch()
        type("zzz nonsense")
        press(KeyEvent.KEYCODE_DPAD_DOWN)

        composeRule.waitUntil(timeoutMillis = 5_000) { fakeSearch.calls == 1 }
        composeRule.onNodeWithText("Searching…").assertIsDisplayed()

        fakeSearch.gate!!.complete(Unit)
        composeRule.waitUntilExactlyOneExists(
            hasText("No results for \"zzz nonsense\" — OK to search"),
            timeoutMillis = 5_000,
        )
    }

    @Test
    fun poundWorksAgainAfterLeavingSearch() {
        openSearch()

        press(KeyEvent.KEYCODE_BACK)
        composeRule.waitUntilExactlyOneExists(hasText("1 Refresh now"), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_POUND)
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)
    }

    // ------------------------------------------- FC-4: digits type as digits

    /**
     * Both fields, both phases: every digit key types its own character -- so
     * the F25's Traditional T9 IME cannot remap "2026" to "a am" before the
     * field sees it -- and a held digit appends once, not once per repeat.
     *
     * The mapping is pinned through the real activity rather than a direct
     * call to `literalDigit`: the proof runner reverts the production change
     * and recompiles these tests, so a test naming the new function would
     * fail to build before it could fail as a test.
     */
    @Test
    fun keypadDigitsTypeLiterallyInEveryFieldAndAHeldDigitAppendsOnce() {
        openSearch()
        assertDigitsTypeLiterally()

        // Search -> More -> Home, then into Add by URL.
        press(KeyEvent.KEYCODE_BACK)
        composeRule.waitUntilExactlyOneExists(hasText("1 Refresh now"), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_BACK)

        openAddUrl()
        assertDigitsTypeLiterally()
    }

    /**
     * Types 0-9 in order, then clears and holds each. Either pass must leave
     * exactly "0123456789": an append that did not consume the key would
     * double every character (the field's own handler would type it too), and
     * a held digit must not append on its repeats.
     */
    private fun assertDigitsTypeLiterally() {
        for (keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) press(keyCode)
        composeRule.onNode(hasSetTextAction()).assertTextEquals("0123456789")

        composeRule.onNode(hasSetTextAction()).performTextClearance()
        for (keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) hold(keyCode, repeats = 3)
        composeRule.onNode(hasSetTextAction()).assertTextEquals("0123456789")
    }

    // -------------------------------------------- GK-20: held OK submits once

    private class CountingFetcher(private val xml: String) : com.crowleysimon.podcasts.network.FeedFetcher {
        var calls = 0

        override suspend fun fetch(
            url: String,
            etag: String?,
            lastModified: String?,
        ): com.crowleysimon.podcasts.network.FetchResult {
            calls++
            return com.crowleysimon.podcasts.network.FetchResult(
                status = 200,
                body = xml,
                etag = null,
                lastModified = null,
            )
        }
    }

    private fun servedXml(title: String = "Held URL Show") = """
        <?xml version="1.0"?>
        <rss version="2.0">
          <channel>
            <title>$title</title>
            <link>https://held.example</link>
            <description>served</description>
          </channel>
        </rss>
    """.trimIndent()

    @Test
    fun heldOkInAddUrlSubmitsExactlyOnce() {
        val fetcher = CountingFetcher(servedXml())
        network.useFetcher(fetcher)
        openAddUrl()
        type("https://held.example/feed.xml")
        val before = fetcher.calls

        hold(KeyEvent.KEYCODE_DPAD_CENTER, repeats = 3)

        composeRule.waitUntilExactlyOneExists(hasText("Preview: ", substring = true), timeoutMillis = 10_000)
        assertEquals(
            "a held OK must fetch exactly once, not once per repeat event",
            before + 1,
            fetcher.calls,
        )
    }

    @Test
    fun heldOkInSearchRunsTheQueryExactlyOnce() {
        fakeSearch.results = emptyList()
        openSearch()
        type("intents")
        val before = fakeSearch.calls

        hold(KeyEvent.KEYCODE_DPAD_CENTER, repeats = 3)

        composeRule.waitUntil(timeoutMillis = 10_000) { fakeSearch.calls > before }
        // Let any unguarded repeats land before counting.
        Thread.sleep(300)
        composeRule.waitForIdle()
        assertEquals(
            "a held OK must run the search exactly once, not once per repeat event",
            before + 1,
            fakeSearch.calls,
        )
    }

    /**
     * The IME takes a raw OK while the field owns focus, so its Search action is
     * the natural type-then-OK path. It must run the live draft once and hand
     * focus to the result list.
     */
    @Test
    fun imeSearchActionSubmitsTheDraftOnceAndFocusesTheResults() {
        fakeSearch.results = podnewsResult()
        openSearch()
        type("podnews")
        val before = fakeSearch.calls

        composeRule.onNode(hasSetTextAction()).performImeAction()

        composeRule.waitUntil(timeoutMillis = 5_000) { fakeSearch.calls == before + 1 }
        composeRule.waitUntilExactlyOneExists(hasText("Podnews Daily"), timeoutMillis = 5_000)
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.waitUntil(timeoutMillis = 5_000) { selectedPodnews() }
        composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText("Podnews Daily")),
            useUnmergedTree = true,
        ).assertIsSelected()
        assertEquals("the IME action must run the query once", before + 1, fakeSearch.calls)
    }

    @Test
    fun rawOkSubmitsTheSearchDraftOnceAndFocusesTheResults() {
        fakeSearch.results = podnewsResult()
        openSearch()
        type("podnews")
        val before = fakeSearch.calls

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        composeRule.waitUntil(timeoutMillis = 5_000) { fakeSearch.calls == before + 1 }
        composeRule.waitUntilExactlyOneExists(hasText("Podnews Daily"), timeoutMillis = 5_000)
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.waitUntil(timeoutMillis = 5_000) { selectedPodnews() }
        composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText("Podnews Daily")),
            useUnmergedTree = true,
        ).assertIsSelected()
        assertEquals("raw OK must run the query once", before + 1, fakeSearch.calls)
    }

    private fun podnewsResult() = listOf(
        PodcastSearchResult(
            collectionId = null,
            title = "Podnews Daily",
            author = "Podnews",
            feedUrl = "https://itunes.example/podnews",
            artworkUrl = null,
            trackCount = null,
            genre = "News",
            country = "USA",
        ),
    )

    private fun selectedPodnews(): Boolean = composeRule.onAllNodes(
        isSelected() and hasAnyDescendant(hasText("Podnews Daily")),
        useUnmergedTree = true,
    ).fetchSemanticsNodes().isNotEmpty()

    // ------------------------------------------------------ AU-2: AddUrl rows

    @Test
    fun addUrlPreviewsANewHttpsFeedAndOpensThePreview() {
        network.useFetcher(CountingFetcher(servedXml()))
        openAddUrl()
        type("https://held.example/feed.xml")
        press(KeyEvent.KEYCODE_DPAD_CENTER)

        composeRule.waitUntilExactlyOneExists(hasText("Preview: ", substring = true), timeoutMillis = 10_000)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntilExactlyOneExists(hasText("1 Subscribe"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Preview").assertIsDisplayed()
    }

    @Test
    fun imeActionAndRawEnterInAddUrlEachSubmitTheUrlExactlyOnce() {
        val fetcher = CountingFetcher(servedXml())
        network.useFetcher(fetcher)
        openAddUrl()
        type("https://held.example/ime.xml")

        // The field owns focus, so the bar promises OK now that the IME action
        // commits the field, with Down still shown as the raw-key fallback.
        composeRule.onNode(hasText("OK") and hasAnyAncestor(hasTestTag("hint-bar")))
            .assertIsDisplayed()
        composeRule.onAllNodes(hasText("Fetch") and hasAnyAncestor(hasTestTag("hint-bar")))
            .assertCountEquals(2)

        composeRule.onNode(hasSetTextAction()).performImeAction()

        composeRule.waitUntilExactlyOneExists(hasText("Preview: ", substring = true), timeoutMillis = 10_000)
        assertEquals("the IME action must fetch exactly once", 1, fetcher.calls)

        // Back to More and Home, then a second AddUrl visit exercises raw Enter.
        press(KeyEvent.KEYCODE_BACK)
        composeRule.waitUntilExactlyOneExists(hasText("1 Refresh now"), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_BACK)
        openAddUrl()
        composeRule.onNode(hasSetTextAction()).performTextClearance()
        type("https://held.example/enter.xml")
        composeRule.onNode(hasSetTextAction()).assertIsFocused()

        press(KeyEvent.KEYCODE_ENTER)

        composeRule.waitUntilExactlyOneExists(hasText("Preview: ", substring = true), timeoutMillis = 10_000)
        assertEquals("raw Enter must fetch exactly once", 2, fetcher.calls)
    }

    @Test
    fun addUrlOpensTheExistingShowForAnAlreadySubscribedFeed() {
        network.useFetcher(CountingFetcher(servedXml("Already Show")))
        openAddUrl()
        type("https://existing.example/feed")
        press(KeyEvent.KEYCODE_DPAD_CENTER)

        composeRule.waitUntilExactlyOneExists(
            hasText("Already subscribed — Open show"),
            timeoutMillis = 10_000,
        )
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntilExactlyOneExists(hasText("Filter: All"), timeoutMillis = 5_000)
        assertEquals(
            "the already-subscribed flow must not create a second podcast",
            1,
            runBlocking { podcasts.activePodcasts().size },
        )
    }

    // ---------------------------------- AddUrl: Down hands focus to the action

    @Test
    fun downLeavesTheFieldAndTheFetchRowSubmitsTheUrl() {
        val fetcher = CountingFetcher(servedXml())
        network.useFetcher(fetcher)
        openAddUrl()
        type("https://held.example/feed.xml")

        // While the field owns focus the bar promises OK through the IME action,
        // with Down still shown as the raw-key fallback.
        composeRule.onNodeWithText("Down").assertIsDisplayed()

        // Down must hand focus to the action row so the IME drops; raw OK on
        // the row then runs the fetch.
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.onNode(hasText("Fetch") and hasAnyAncestor(hasTestTag("addurl-action")))
            .assertIsDisplayed()
        composeRule.onNodeWithTag("addurl-action").assertIsFocused()

        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntilExactlyOneExists(hasText("Preview: ", substring = true), timeoutMillis = 10_000)
        assertEquals("OK on the Fetch row must fetch exactly once", 1, fetcher.calls)
    }

    @Test
    fun downLeavesTheFieldAndTheActionRowOpensAnAlreadySubscribedShow() {
        network.useFetcher(CountingFetcher(servedXml("Already Show")))
        openAddUrl()
        type("https://existing.example/feed")

        press(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntilExactlyOneExists(
            hasText("Already subscribed — Open show"),
            timeoutMillis = 10_000,
        )

        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntilExactlyOneExists(hasText("Filter: All"), timeoutMillis = 5_000)
        assertEquals(
            "the already-subscribed flow must not create a second podcast",
            1,
            runBlocking { podcasts.activePodcasts().size },
        )
    }

    @Test
    fun upFromAddUrlActionRowReturnsFocusToTheUrlField() {
        openAddUrl()
        type("https://example.com/feed.xml")

        press(KeyEvent.KEYCODE_DPAD_DOWN)
        composeRule.onNode(hasSetTextAction()).assertIsNotFocused()
        composeRule.onNodeWithTag("addurl-action").assertIsFocused()

        // Up from the action row must return focus to the URL field instead of wrapping.
        press(KeyEvent.KEYCODE_DPAD_UP)
        composeRule.onNode(hasSetTextAction()).assertIsFocused()
    }

    private companion object {
        const val SHOW_TITLE = "Existing Show"
        const val EPISODE_ID = "gates-episode"
        const val EPISODE_TITLE = "Intents episode"
    }
}
