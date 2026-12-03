package com.crowleysimon.podcasts

import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.downloads.AutoDownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.feed.ChapterRefresher
import com.crowleysimon.podcasts.feed.FeedParser
import com.crowleysimon.podcasts.feed.PodcastFeedParser
import com.crowleysimon.podcasts.network.FeedFetcher
import com.crowleysimon.podcasts.network.HttpFeedFetcher
import com.crowleysimon.podcasts.network.NetworkStatus
import com.crowleysimon.podcasts.network.PodcastSearchClient
import com.crowleysimon.podcasts.network.PodcastSearchResult
import com.crowleysimon.podcasts.notifications.EpisodeNotifier
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.FakeEpisodeNotifier
import com.crowleysimon.podcasts.testing.FakeDownloadScheduler
import com.crowleysimon.podcasts.testing.FakePodcastSearchClient
import com.crowleysimon.podcasts.testing.MockPodcastNetworkRule
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.grantNotificationPermission
import com.crowleysimon.podcasts.work.RefreshRunner
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The service tier for podcasts: a *real* feed document, fetched over real HTTP by the
 * real [HttpFeedFetcher], parsed by the real [PodcastFeedParser], applied by the real
 * [RefreshRunner] into real Room — with a [okhttp3.mockwebserver.MockWebServer] as the
 * only fake, and it sitting at the network boundary.
 *
 * Everything below that line is faked in the existing suite. `RefreshRunnerTest` proves
 * the runner *counts* new episodes from a hand-built `ParsedPodcast`; the route tests
 * prove the screens call `refreshNow()`. Neither answers the question a user actually has
 * when they add a show: does a real RSS document end up as real episode rows, and do
 * those rows then show up where the user is looking?
 *
 * The `pubDate`s are offsets from the *injected* clock rather than fixed dates, so
 * the newest-first ordering assertions below are about the ordering and not about a
 * particular day.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class MockFeedRefreshFlowTest {
    @get:Rule(order = -1)
    val network = MockPodcastNetworkRule()

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var episodes: EpisodeRepository

    @Inject
    lateinit var downloads: DownloadRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var notifier: EpisodeNotifier

    @Inject
    lateinit var chapters: ChapterRefresher

    @Inject
    lateinit var autoDownload: AutoDownloadEnqueuer

    @Inject
    lateinit var networkStatus: NetworkStatus

    @Inject
    lateinit var downloadScheduler: DownloadScheduler

    @Inject
    lateinit var searchClient: PodcastSearchClient

    @Inject
    lateinit var clock: Clock

    private val searchClientFake: FakePodcastSearchClient
        get() = searchClient as FakePodcastSearchClient

    private var podcastId: String = ""

    @Before
    fun setUp() {
        hiltRule.inject()
        // The digest is behind the notifications setting, which defaults to on; grant the
        // system permission so the notification path is the one under test, not the prompt.
        grantNotificationPermission()
        runBlocking {
            database.clearAllTables()
            podcastId = podcasts.addPodcast(
                title = "Seeded Show",
                feedUrl = network.url(),
                siteUrl = null,
                descriptionHtml = null,
                author = null,
                imageUrl = null,
            )
        }
        // The production runner, wired by hand to the same real collaborators Hilt would
        // pick in a release build, so this exercises the class under test rather than a
        // re-implementation of it.
        network.useRealRefresher(
            RefreshRunner(
                podcasts = podcasts,
                episodes = episodes,
                fetcher = HttpFeedFetcher(OkHttpClient()) as FeedFetcher,
                parser = PodcastFeedParser() as FeedParser,
                notifier = notifier,
                settings = settings,
                chapters = chapters,
                autoDownload = autoDownload,
                network = networkStatus,
                clock = clock,
            ),
        )
    }

    // ------------------------------------------------------------------ refresh

    @Test
    fun refreshingFromMoreFetchesARealDocumentIntoRoomAndShowsItsEpisodes() {
        network.enqueueFeed(
            title = "Served Show",
            author = "Served Author",
            items = listOf(
                servedItem("served-1", "Served episode one", hoursAgo = 3),
                servedItem("served-2", "Served episode two", hoursAgo = 1),
            ),
            etag = "\"v1\"",
        )
        awaitHome()
        openMoreRow(1, "Refresh now")

        // The summary the user sees comes from the real runner's real count, and it is on
        // the More screen because that is where Refresh now lives.
        composeRule.waitUntilExactlyOneExists(hasText("2 new · 0 failed"), timeoutMillis = 10_000)

        // Back on the home list the fetched episodes are what the user can act on, newest
        // first. The feed name rides on every row, so the titles are what identify them.
        back()
        composeRule.waitUntilExactlyOneExists(hasText("Served episode two"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Served episode two").assertIsDisplayed()
        composeRule.onNodeWithText("Served episode one").assertIsDisplayed()

        // The same facts read back out of Room, so a screen that rendered the summary
        // without storing anything could not pass this.
        val stored = runBlocking { episodesForShow() }
        assertEquals(listOf("Served episode two", "Served episode one"), stored.map { it.title })
        assertEquals(listOf("served-2", "served-1"), stored.map { it.guid })
        assertEquals(
            listOf("https://served.example/2", "https://served.example/1"),
            stored.map { it.link },
        )
        // The enclosure URL is the only thing a player can use, so it is the field a
        // parser bug would break first.
        assertEquals(
            listOf("https://served.example/2.mp3", "https://served.example/1.mp3"),
            stored.map { it.audioUrl },
        )
        assertTrue(
            "the parsed body should reach Room, not just the title",
            stored.all { it.descriptionHtml!!.contains("Served episode body") },
        )
        assertTrue("nothing should be played yet", stored.none { it.played })

        // The document's own metadata replaced the seeded placeholder, which is what a
        // user sees on the Subscriptions screen afterwards.
        val podcast = runBlocking { podcasts.getPodcast(podcastId)!! }
        assertEquals("Served Show", podcast.title)
        assertEquals("Served Author", podcast.author)
        assertEquals("https://served.example", podcast.siteUrl)
        assertEquals("success", podcast.lastResult)
        assertEquals("\"v1\"", podcast.etag)
        assertNotNull("the feed should record a fetch time", podcast.lastFetchedAt)

        // One digest, from the one fetch that brought new episodes.
        assertEquals(listOf(2 to 1), (notifier as FakeEpisodeNotifier).digests)
    }

    @Test
    fun aSecondFetchReplaysTheStoredEtagAndStoresNothingNew() {
        network.enqueueFeed(
            title = "Served Show",
            items = listOf(servedItem("served-1", "Served episode one")),
            etag = "\"v7\"",
        )
        awaitHome()
        openMoreRow(1, "Refresh now")
        composeRule.waitUntilExactlyOneExists(hasText("1 new · 0 failed"), timeoutMillis = 10_000)

        // The first fetch replayed the seeded absence of an ETag; drop it so the request
        // read below is unambiguously the second, conditional one.
        network.drainRequests()
        network.enqueueNotModified()
        // Refresh now leaves the More screen open, so the second fetch is the same number
        // key pressed again rather than a fresh trip from Home.
        press(KeyEvent.KEYCODE_1)
        composeRule.waitUntilExactlyOneExists(hasText("0 new · 0 failed"), timeoutMillis = 10_000)

        // The conditional header really went out, which is the point of storing the ETag.
        assertEquals("\"v7\"", network.takeConditionalRequest())
        assertEquals(1, runBlocking { episodesForShow().size })
        // Still one digest: the 304 brought nothing.
        assertEquals(listOf(1 to 1), (notifier as FakeEpisodeNotifier).digests)
    }

    @Test
    fun aFailingFeedRecordsItsStatusAndTheHomeBannerOffersARetry() {
        network.enqueue(status = 503)
        awaitHome()
        openMoreRow(1, "Refresh now")
        composeRule.waitUntilExactlyOneExists(hasText("0 new · 1 failed"), timeoutMillis = 10_000)

        val podcast = runBlocking { podcasts.getPodcast(podcastId)!! }
        assertEquals("error", podcast.lastResult)
        assertEquals("HTTP 503", podcast.errorMessage)

        // Back on the home list the banner is the user's only sign the refresh failed.
        back()
        composeRule.waitUntilExactlyOneExists(
            hasText("Some shows failed to refresh — OK to retry"),
            timeoutMillis = 5_000,
        )
        composeRule.onNodeWithText("Some shows failed to refresh — OK to retry").assertIsDisplayed()
    }

    @Test
    fun refreshEnqueuesAutoDownloadsOnlyForAShowThatAsksForThem() {
        runBlocking {
            val podcast = podcasts.getPodcast(podcastId)!!
            database.podcastDao().upsertPodcast(
                podcast.copy(autoDownload = true, autoDownloadCount = 1, notifyNewEpisodes = true),
            )
        }
        network.enqueueFeed(
            title = "Served Show",
            items = listOf(
                servedItem("served-1", "Served episode one", hoursAgo = 3),
                servedItem("served-2", "Served episode two", hoursAgo = 1),
            ),
        )
        awaitHome()
        openMoreRow(1, "Refresh now")
        composeRule.waitUntilExactlyOneExists(hasText("2 new · 0 failed"), timeoutMillis = 10_000)

        // Auto-download is the interaction between two features — the refresh pipeline and
        // the download scheduler — and the cap is the show's own count, so exactly the
        // newest episode is handed to the scheduler and the older one is not.
        val scheduler = downloadScheduler as FakeDownloadScheduler
        composeRule.waitUntil(timeoutMillis = 5_000) {
            scheduler.enqueued.isNotEmpty()
        }
        assertEquals(1, scheduler.enqueued.size)
        val queuedId = scheduler.enqueued.single()
        assertEquals("Served episode two", runBlocking { episodes.getEpisode(queuedId)!!.title })
        // And the row is marked as queued in Room, not just handed to the scheduler.
        assertEquals(
            DownloadState.QUEUED.name,
            runBlocking { episodes.getEpisode(queuedId)!!.downloadState },
        )
    }

    // ------------------------------------------------- subscribe to a new feed

    @Test
    fun subscribingFromThePreviewScreenFetchesTheServedDocumentAndStoresItsEpisodes() {
        runBlocking { database.clearAllTables() }
        // The search result is the only part of this journey that is not the network: the
        // catalogue is a separate service. Everything after it — the preview's own fetch,
        // the subscribe, and the refresh subscribe triggers — is the real pipeline.
        val served = network.url()
        searchClientFake.results = listOf(
            PodcastSearchResult(
                collectionId = 1,
                title = "Catalogue Title",
                author = "Catalogue Author",
                feedUrl = served,
                artworkUrl = null,
                trackCount = 99,
                genre = null,
                country = null,
            ),
        )
        // The preview screen fetches the feed itself when the search result carries no
        // parsed document, and subscribe refreshes it again. Two responses, two fetches.
        repeat(2) {
            network.enqueueFeed(
                title = "Discovered Show",
                author = "Discovered Author",
                items = listOf(
                    servedItem("discovered-1", "Discovered episode one", hoursAgo = 2),
                    servedItem("discovered-2", "Discovered episode two", hoursAgo = 1),
                ),
            )
        }
        awaitHome()
        openMoreRow(9, "Search")
        composeRule.waitUntilExactlyOneExists(hasSetTextAction(), timeoutMillis = 5_000)
        composeRule.onNode(hasSetTextAction()).performTextInput("discovered")
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntilExactlyOneExists(hasText("Catalogue Title"), timeoutMillis = 5_000)

        composeRule.onNodeWithText("Catalogue Title").performClick()
        // The preview fetched and parsed the served document over real HTTP, and the
        // document's own facts are what the user is shown: two items, not the 99 the
        // catalogue claimed, and the channel's description, which the search result had
        // no field for at all.
        composeRule.waitUntilExactlyOneExists(hasText("2 episodes"), timeoutMillis = 10_000)
        composeRule.onNodeWithText("2 episodes").assertIsDisplayed()
        composeRule.onNodeWithText("A served show").assertIsDisplayed()

        composeRule.onNodeWithText("1 Subscribe").performClick()
        // Subscribe opens the show screen and only *then* refreshes, so the episodes land
        // after the route does. Waiting for a row is what makes the Room assertions below
        // about the finished refresh rather than a race with it.
        composeRule.waitUntilExactlyOneExists(
            hasText("Discovered episode two"),
            timeoutMillis = 10_000,
        )

        // The refresh replaced the catalogue's placeholder name with the served
        // document's own metadata, and the episodes are real rows, not screen state.
        val podcast = runBlocking { podcasts.activePodcasts().single() }
        assertEquals(served, podcast.feedUrl)
        assertEquals("Discovered Show", podcast.title)
        assertEquals("Discovered Author", podcast.author)
        assertEquals("success", podcast.lastResult)
        val stored = runBlocking { episodesForShow(podcast.id) }
        assertEquals(
            listOf("Discovered episode two", "Discovered episode one"),
            stored.map { it.title },
        )
        assertEquals(
            listOf("https://served.example/2.mp3", "https://served.example/1.mp3"),
            stored.map { it.audioUrl },
        )
    }

    // ------------------------------------------------------------------ helpers

    private suspend fun episodesForShow(id: String = podcastId) =
        database.podcastDao().episodesForPodcast(id).sortedByDescending {
            it.publishedAt ?: it.firstSeenAt
        }

    /**
     * A served item whose `pubDate` is a real offset from the *injected* clock, so the
     * newest-first assertions are about ordering rather than about a particular day.
     */
    private fun servedItem(
        guid: String,
        title: String,
        hoursAgo: Long = 0L,
    ) = MockPodcastNetworkRule.FeedItem(
        title = title,
        guid = guid,
        link = "https://served.example/${guid.substringAfter('-')}",
        audioUrl = "https://served.example/${guid.substringAfter('-')}.mp3",
        pubDate = RFC_1123.format(
            Instant.ofEpochMilli(clock.millis()).minus(hoursAgo, ChronoUnit.HOURS)
                .atZone(ZoneOffset.UTC),
        ),
    )

    private fun awaitHome() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 10_000)
    }

    private fun back() = press(KeyEvent.KEYCODE_BACK)

    private fun press(keyCode: Int) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode) }
    }

    private fun openMore() {
        awaitHome()
        press(KeyEvent.KEYCODE_STAR)
        composeRule.waitUntilExactlyOneExists(hasText("More"), timeoutMillis = 5_000)
    }

    /**
     * Enters a More-screen row by its number key, as a keypad user would. The numbered
     * label is asserted on the More screen *before* the press, so a test that never
     * navigated cannot reach the wait that follows.
     */
    private fun openMoreRow(number: Int, label: String) {
        openMore()
        composeRule.onNodeWithText("$number $label", substring = true).assertIsDisplayed()
        press(KeyEvent.KEYCODE_0 + number)
        composeRule.waitForIdle()
    }

    private companion object {
        val RFC_1123: DateTimeFormatter = DateTimeFormatter.RFC_1123_DATE_TIME
    }
}
