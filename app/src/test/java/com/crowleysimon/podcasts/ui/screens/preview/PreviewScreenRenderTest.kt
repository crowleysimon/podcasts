package com.crowleysimon.podcasts.ui.screens.preview

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.feed.FeedDiscovery
import com.crowleysimon.podcasts.feed.FeedParser
import com.crowleysimon.podcasts.feed.ParsedEpisode
import com.crowleysimon.podcasts.feed.ParsedPodcast
import com.crowleysimon.podcasts.network.FeedFetcher
import com.crowleysimon.podcasts.network.FetchResult
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
import com.crowleysimon.podcasts.testing.FakeRefresher
import com.crowleysimon.podcasts.testing.installFakeImageLoader
import com.crowleysimon.podcasts.ui.nav.PreviewArgs
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.PreviewScreenRenderRobot

/**
 * PreviewScreen itself had no render test — the existing PreviewScreenTest only
 * covers websiteUrl. This is the subscribe/commit screen, so the show metadata
 * and the three actions have to actually appear.
 */
@RunWith(RobolectricTestRunner::class)
class PreviewScreenRenderTest {
    @get:Rule
    val robot = PreviewScreenRenderRobot()

    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))
    private val refresher = FakeRefresher()

    private val openedShows = mutableListOf<String>()
    private var closed = 0

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        installFakeImageLoader(context)
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        drainMainLooperUntil { viewModel.viewModelScope.coroutineContext[Job]?.isCompleted == true }
        runBlocking { viewModel.viewModelScope.coroutineContext[Job]?.join() }
        database.close()
    }

    private class FailingFetcher : FeedFetcher {
        override suspend fun fetch(url: String, etag: String?, lastModified: String?): FetchResult =
            FetchResult(500, null, null, null)
    }

    private class StaticParser : FeedParser {
        override suspend fun parse(xml: String): ParsedPodcast = ParsedPodcast(
            title = "Discovered Show",
            author = null,
            descriptionHtml = null,
            imageUrl = null,
            siteUrl = null,
            episodes = emptyList(),
        )
    }

    private val viewModel: PreviewViewModel by lazy {
        PreviewViewModel(podcasts, FeedDiscovery(FailingFetcher(), StaticParser()), refresher)
    }

    private fun showScreen(args: PreviewArgs) {
        robot.setContent {
            PreviewScreen(
                args = args,
                onOpenShow = { openedShows += it },
                onBack = { closed++ },
                viewModel = viewModel,
            )
        }
        robot.assertTextDisplayed(context.getString(R.string.title_preview))
    }

    private fun str(id: Int) = context.getString(id)

    private fun parsed() = ParsedPodcast(
        title = "Feed Show",
        author = null,
        descriptionHtml = "<p>About the show</p>",
        imageUrl = null,
        siteUrl = "https://example.com",
        episodes = listOf(
            ParsedEpisode(
                guid = "g1",
                title = "One",
                descriptionHtml = null,
                link = null,
                audioUrl = "https://example.com/1.mp3",
                audioLengthBytes = null,
                audioMimeType = null,
                durationSeconds = null,
                publishedAt = 1_000,
                imageUrl = null,
                seasonNumber = null,
                episodeNumber = null,
                chaptersUrl = null,
            ),
        ),
    )

    @Test
    fun `the feed metadata is rendered and the three actions are numbered`() {
        showScreen(
            PreviewArgs(
                feedUrl = "https://example.com/feed",
                title = "Feed Show",
                author = "Feed Author",
                genre = "Tech",
                parsed = parsed(),
            ),
        )

        robot.assertTextDisplayed("Feed Show")
        robot.assertTextDisplayed("Feed Author")
        robot.assertTextDisplayed("Tech")
        // fromHtml on a <p> keeps the trailing newline, so match on a substring.
        robot.awaitExactText("About the show", substring = true, timeoutMillis = 5_000,)
        robot.assertTextDisplayed("About the show", substring = true)
        robot.assertTextDisplayed("1 " + str(R.string.preview_subscribe))
        robot.assertTextDisplayed("2 " + str(R.string.action_open_website))
        robot.assertTextDisplayed("3 " + str(R.string.action_share_feed))
    }

    @Test
    fun `the episode count comes from the parsed feed`() {
        showScreen(PreviewArgs(feedUrl = "https://example.com/feed", parsed = parsed()))

        robot.assertTextDisplayed("1 episode")
    }

    @Test
    fun `the itunes track count is used when there is no parsed feed`() {
        showScreen(
            PreviewArgs(
                feedUrl = "https://example.com/feed",
                title = "iTunes Show",
                trackCount = 12,
            ),
        )

        robot.assertTextDisplayed("12 episodes")
    }

    @Test
    fun `the title falls back to the feed url when nothing else is known`() {
        showScreen(PreviewArgs(feedUrl = "https://example.com/feed"))

        robot.assertTextDisplayed("https://example.com/feed")
    }

    @Test
    fun `an already-subscribed feed offers to open the show instead of subscribing`() {
        runBlocking {
            podcasts.addPodcast("Existing", "https://example.com/feed", null, null, null, null)
        }
        showScreen(PreviewArgs(feedUrl = "https://example.com/feed", title = "Existing"))

        // The existing-podcast lookup is async, so wait for the label to flip.
        robot.awaitExactText("1 " + str(R.string.preview_open_show), timeoutMillis = 5_000,)
        robot.assertTextDisplayed("1 " + str(R.string.preview_open_show))
        robot.assertTextAbsent("1 " + str(R.string.preview_subscribe))
    }

    @Test
    fun `the hint bar is hidden on the preview screen`() {
        showScreen(PreviewArgs(feedUrl = "https://example.com/feed", title = "Feed Show"))

        robot.assertTagAbsent("hint-bar")
        robot.assertTextAbsent(str(R.string.hint_close))
    }
}
