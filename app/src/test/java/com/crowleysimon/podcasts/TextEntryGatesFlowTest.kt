package com.crowleysimon.podcasts

import android.view.KeyEvent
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
import com.crowleysimon.podcasts.testing.robots.TextEntryGatesFlowRobot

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
    val robot = TextEntryGatesFlowRobot()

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
        robot.runOnActivity { dispatchKey(keyCode) }
        robot.waitForIdle()
    }

    /**
     * The real hold stream (`DOWN(0), DOWN(1), … UP`) through the activity, one
     * event per frame, as `KeyEventFlowTest` does.
     */
    private fun hold(keyCode: Int, repeats: Int) {
        for (event in holdKeyEvents(keyCode, repeats)) {
            robot.runOnActivity { dispatchKeyEvent(event) }
            robot.waitForIdle()
        }
    }

    private fun openMoreRow(number: Int, label: String) {
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_STAR)
        robot.awaitExactText("$number $label", substring = true, timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_0 + number)
        robot.waitForIdle()
    }

    private fun openAddUrl() {
        openMoreRow(5, "Add by URL")
        robot.awaitExactText("URL: ", substring = true, timeoutMillis = 5_000)
    }

    private fun openSearch() {
        openMoreRow(9, "Search")
        robot.awaitExactTextInput(timeoutMillis = 5_000)
    }

    private fun type(text: String) {
        robot.typeIntoTextField(text)
    }

    // ------------------------------------------- FC-6: the Search field gate

    @Test
    fun starAndPoundAreInertWhileTheSearchFieldIsFocused() {
        openSearch()

        press(KeyEvent.KEYCODE_STAR)
        robot.waitForIdle()
        robot.assertTextDisplayed("Search: ", substring = true)
        robot.assertTextAbsent("1 Refresh now")

        press(KeyEvent.KEYCODE_POUND)
        robot.waitForIdle()
        robot.assertTextDisplayed("Search: ", substring = true)
        robot.assertTextAbsent("Now Playing")
    }

    @Test
    fun poundWorksAgainOnceSearchResultsOwnFocus() {
        fakeSearch.results = emptyList()
        openSearch()
        type("intents")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.awaitExactText("IN YOUR SUBSCRIPTIONS", timeoutMillis = 5_000)
        // The field keeps focus when no iTunes results arrive, so Down moves to
        // the local result and re-enables the shortcuts.
        press(KeyEvent.KEYCODE_DPAD_DOWN)

        press(KeyEvent.KEYCODE_POUND)
        robot.awaitExactText("Now Playing", timeoutMillis = 5_000)
    }

    @Test
    fun downLeavesTheFieldAndRunsTheSearch() {
        fakeSearch.results = emptyList()
        openSearch()
        type("zzz nonsense")

        // While the field owns focus the bar promises Down, not OK: the IME
        // swallows the field's OK and Back only backspaces.
        robot.assertTextDisplayed("to search")

        // Down runs the live draft and hands focus to the empty-state row, so
        // the IME drops and the keypad can reach the results.
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.assertTextInputNotFocused()
        robot.waitUntil(timeoutMillis = 5_000) { fakeSearch.calls == 1 }
        robot.awaitExactText("No results for \"zzz nonsense\" — OK to search", timeoutMillis = 5_000,)
        robot.assertTagAbsent("hint-bar")
        robot.assertTextAbsent("Close")
        assertEquals("Down must run the search once", 1, fakeSearch.calls)

        // Hardware shortcuts are live again once the field is behind the row.
        press(KeyEvent.KEYCODE_POUND)
        robot.awaitExactText("Now Playing", timeoutMillis = 5_000)
    }

    @Test
    fun downShowsSearchingWhileTheRequestIsInFlight() {
        fakeSearch.results = emptyList()
        fakeSearch.gate = CompletableDeferred()
        openSearch()
        type("zzz nonsense")
        press(KeyEvent.KEYCODE_DPAD_DOWN)

        robot.waitUntil(timeoutMillis = 5_000) { fakeSearch.calls == 1 }
        robot.assertTextDisplayed("Searching…")

        fakeSearch.gate!!.complete(Unit)
        robot.awaitExactText("No results for \"zzz nonsense\" — OK to search", timeoutMillis = 5_000,)
    }

    @Test
    fun poundWorksAgainAfterLeavingSearch() {
        openSearch()

        press(KeyEvent.KEYCODE_BACK)
        robot.awaitExactText("1 Refresh now", timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_POUND)
        robot.awaitExactText("Now Playing", timeoutMillis = 5_000)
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
        robot.awaitExactText("1 Refresh now", timeoutMillis = 5_000)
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
        robot.assertTextInputText("0123456789")

        robot.clearTextInput()
        for (keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) hold(keyCode, repeats = 3)
        robot.assertTextInputText("0123456789")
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

        robot.awaitExactText("Preview: ", substring = true, timeoutMillis = 10_000)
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

        robot.waitUntil(timeoutMillis = 10_000) { fakeSearch.calls > before }
        // Let any unguarded repeats land before counting.
        Thread.sleep(300)
        robot.waitForIdle()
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

        robot.submitTextInput()

        robot.waitUntil(timeoutMillis = 5_000) { fakeSearch.calls == before + 1 }
        robot.awaitExactText("Podnews Daily", timeoutMillis = 5_000)
        robot.assertTextInputNotFocused()
        robot.waitUntil(timeoutMillis = 5_000) { selectedPodnews() }
        robot.assertSelectedRow("Podnews Daily")
        assertEquals("the IME action must run the query once", before + 1, fakeSearch.calls)
    }

    @Test
    fun rawOkSubmitsTheSearchDraftOnceAndFocusesTheResults() {
        fakeSearch.results = podnewsResult()
        openSearch()
        type("podnews")
        val before = fakeSearch.calls

        press(KeyEvent.KEYCODE_DPAD_CENTER)

        robot.waitUntil(timeoutMillis = 5_000) { fakeSearch.calls == before + 1 }
        robot.awaitExactText("Podnews Daily", timeoutMillis = 5_000)
        robot.assertTextInputNotFocused()
        robot.waitUntil(timeoutMillis = 5_000) { selectedPodnews() }
        robot.assertSelectedRow("Podnews Daily")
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

    private fun selectedPodnews(): Boolean = (robot.selectedRowCount("Podnews Daily") > 0)

    // ------------------------------------------------------ AU-2: AddUrl rows

    @Test
    fun addUrlPreviewsANewHttpsFeedAndOpensThePreview() {
        network.useFetcher(CountingFetcher(servedXml()))
        openAddUrl()
        type("https://held.example/feed.xml")
        press(KeyEvent.KEYCODE_DPAD_CENTER)

        robot.awaitExactText("Preview: ", substring = true, timeoutMillis = 10_000)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.awaitExactText("1 Subscribe", timeoutMillis = 5_000)
        robot.assertTextDisplayed("Preview")
    }

    @Test
    fun imeActionAndRawEnterInAddUrlEachSubmitTheUrlExactlyOnce() {
        val fetcher = CountingFetcher(servedXml())
        network.useFetcher(fetcher)
        openAddUrl()
        type("https://held.example/ime.xml")

        // The field owns focus, so the bar promises OK now that the IME action
        // commits the field, with Down still shown as the raw-key fallback.
        robot.assertTextInsideTagDisplayed("OK", "hint-bar")
        robot.assertTextInsideTagCount(2, "Fetch", "hint-bar")

        robot.submitTextInput()

        robot.awaitExactText("Preview: ", substring = true, timeoutMillis = 10_000)
        assertEquals("the IME action must fetch exactly once", 1, fetcher.calls)

        // Back to More and Home, then a second AddUrl visit exercises raw Enter.
        press(KeyEvent.KEYCODE_BACK)
        robot.awaitExactText("1 Refresh now", timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_BACK)
        openAddUrl()
        robot.clearTextInput()
        type("https://held.example/enter.xml")
        robot.assertTextInputFocused()

        press(KeyEvent.KEYCODE_ENTER)

        robot.awaitExactText("Preview: ", substring = true, timeoutMillis = 10_000)
        assertEquals("raw Enter must fetch exactly once", 2, fetcher.calls)
    }

    @Test
    fun addUrlOpensTheExistingShowForAnAlreadySubscribedFeed() {
        network.useFetcher(CountingFetcher(servedXml("Already Show")))
        openAddUrl()
        type("https://existing.example/feed")
        press(KeyEvent.KEYCODE_DPAD_CENTER)

        robot.awaitExactText("Already subscribed — Open show", timeoutMillis = 10_000,)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.awaitExactText("Filter: All", timeoutMillis = 5_000)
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
        robot.assertTextDisplayed("Down")

        // Down must hand focus to the action row so the IME drops; raw OK on
        // the row then runs the fetch.
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.assertTextInputNotFocused()
        robot.assertTextInsideTagDisplayed("Fetch", "addurl-action")
        robot.assertTagFocused("addurl-action")

        press(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.awaitExactText("Preview: ", substring = true, timeoutMillis = 10_000)
        assertEquals("OK on the Fetch row must fetch exactly once", 1, fetcher.calls)
    }

    @Test
    fun downLeavesTheFieldAndTheActionRowOpensAnAlreadySubscribedShow() {
        network.useFetcher(CountingFetcher(servedXml("Already Show")))
        openAddUrl()
        type("https://existing.example/feed")

        press(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.assertTextInputNotFocused()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.awaitExactText("Already subscribed — Open show", timeoutMillis = 10_000,)

        press(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.awaitExactText("Filter: All", timeoutMillis = 5_000)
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
        robot.assertTextInputNotFocused()
        robot.assertTagFocused("addurl-action")

        // Up from the action row must return focus to the URL field instead of wrapping.
        press(KeyEvent.KEYCODE_DPAD_UP)
        robot.assertTextInputFocused()
    }

    private companion object {
        const val SHOW_TITLE = "Existing Show"
        const val EPISODE_ID = "gates-episode"
        const val EPISODE_TITLE = "Intents episode"
    }
}
