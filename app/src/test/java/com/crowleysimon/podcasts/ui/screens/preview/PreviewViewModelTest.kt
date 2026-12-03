package com.crowleysimon.podcasts.ui.screens.preview

import androidx.lifecycle.viewModelScope
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.feed.FeedDiscovery
import com.crowleysimon.podcasts.feed.FeedParser
import com.crowleysimon.podcasts.feed.ParsedEpisode
import com.crowleysimon.podcasts.feed.ParsedPodcast
import com.crowleysimon.podcasts.network.FeedFetcher
import com.crowleysimon.podcasts.network.FetchResult
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import com.crowleysimon.podcasts.ui.nav.PreviewArgs
import com.crowleysimon.podcasts.work.RefreshSummary
import com.crowleysimon.podcasts.work.Refresher
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PreviewViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class FakeRefresher : Refresher {
        val refreshed = mutableListOf<String>()
        override suspend fun refreshAll(): RefreshSummary = RefreshSummary(0, 0)
        override suspend fun refreshFeed(podcastId: String): RefreshSummary {
            refreshed += podcastId
            return RefreshSummary(1, 0)
        }
    }

    private class NoopFetcher : FeedFetcher {
        override suspend fun fetch(url: String, etag: String?, lastModified: String?): FetchResult =
            FetchResult(500, null, null, null)
    }

    private class NoopParser : FeedParser {
        override suspend fun parse(xml: String): ParsedPodcast =
            ParsedPodcast("x", null, null, null, null, emptyList())
    }

    private class GatedFetcher : FeedFetcher {
        private val gates = mutableMapOf<String, CompletableDeferred<String>>()

        override suspend fun fetch(url: String, etag: String?, lastModified: String?): FetchResult {
            val body = gates.getOrPut(url) { CompletableDeferred() }.await()
            return FetchResult(200, body, null, null)
        }

        fun release(url: String, body: String) {
            gates.getOrPut(url) { CompletableDeferred() }.complete(body)
        }
    }

    private class EchoParser : FeedParser {
        override suspend fun parse(xml: String): ParsedPodcast =
            ParsedPodcast(
                title = xml,
                author = null,
                descriptionHtml = "<p>$xml</p>",
                imageUrl = null,
                siteUrl = null,
                episodes = emptyList(),
            )
    }

    private class StaticFetcher : FeedFetcher {
        override suspend fun fetch(url: String, etag: String?, lastModified: String?): FetchResult =
            FetchResult(200, "<rss/>", null, null)
    }

    private class SiteUrlParser : FeedParser {
        override suspend fun parse(xml: String): ParsedPodcast =
            ParsedPodcast(
                title = "Discovered",
                author = null,
                descriptionHtml = null,
                imageUrl = null,
                siteUrl = "https://example.com",
                episodes = emptyList(),
            )
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
    }

    private val viewModels = mutableListOf<PreviewViewModel>()

    @After
    fun tearDown() {
        runBlocking {
            viewModels.forEach { vm ->
                vm.viewModelScope.cancel()
                vm.viewModelScope.coroutineContext[Job]?.join()
            }
        }
        database.close()
    }

    private fun viewModel(discovery: FeedDiscovery, refresher: Refresher = FakeRefresher()): PreviewViewModel =
        PreviewViewModel(podcasts, discovery, refresher).also { viewModels += it }

    @Test
    fun `subscribe adds the podcast and refreshes it`() = runTest {
        val refresher = FakeRefresher()
        val vm = viewModel(FeedDiscovery(NoopFetcher(), NoopParser()), refresher)
        vm.load(
            PreviewArgs(
                feedUrl = "https://example.com/feed",
                title = "From iTunes",
                author = "Author",
                artworkUrl = "https://example.com/art.jpg",
                genre = "Tech",
                trackCount = 12,
                parsed = ParsedPodcast(
                    title = "From feed",
                    author = null,
                    descriptionHtml = "<p>About</p>",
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
                ),
            ),
        )
        kotlinx.coroutines.delay(50)
        assertEquals("https://example.com", vm.siteUrl.value)

        var subscribedId: String? = null
        vm.subscribe { subscribedId = it }
        kotlinx.coroutines.delay(50)

        val podcast = podcasts.getPodcast(subscribedId!!)!!
        assertEquals("From iTunes", podcast.title)
        assertEquals("https://example.com/feed", podcast.feedUrl)
        assertEquals("https://example.com", podcast.siteUrl)
        assertEquals(listOf(subscribedId), refresher.refreshed)
    }

    @Test
    fun `a discovered site url is used for the website and persisted on subscribe`() = runTest {
        val vm = viewModel(FeedDiscovery(StaticFetcher(), SiteUrlParser()))
        vm.load(PreviewArgs(feedUrl = "https://example.com/feed"))
        kotlinx.coroutines.delay(50)

        assertEquals("https://example.com", vm.siteUrl.value)

        var subscribedId: String? = null
        vm.subscribe { subscribedId = it }
        kotlinx.coroutines.delay(50)

        assertEquals("https://example.com", podcasts.getPodcast(subscribedId!!)!!.siteUrl)
    }

    @Test
    fun `subscribing to an existing feed opens it instead of inserting`() = runTest {
        val existing = podcasts.addPodcast("Existing", "https://example.com/feed", null, null, null, null)
        val vm = viewModel(FeedDiscovery(NoopFetcher(), NoopParser()))
        vm.load(PreviewArgs(feedUrl = "https://example.com/feed"))
        kotlinx.coroutines.delay(50)

        var subscribedId: String? = null
        vm.subscribe { subscribedId = it }
        kotlinx.coroutines.delay(50)

        assertEquals(existing, subscribedId)
        assertEquals(1, podcasts.observePodcasts().first().size)
    }

    @Test
    fun `a slow older load cannot clobber a newer preview`() = runTest {
        val fetcher = GatedFetcher()
        val vm = viewModel(FeedDiscovery(fetcher, EchoParser()))

        vm.load(PreviewArgs(feedUrl = "https://example.com/slow"))
        vm.load(PreviewArgs(feedUrl = "https://example.com/fast", title = "Fast Show"))

        fetcher.release("https://example.com/fast", "fast")
        advanceUntilIdle()
        fetcher.release("https://example.com/slow", "slow")
        advanceUntilIdle()

        assertEquals("Fast Show", vm.title.value)
        assertEquals("<p>fast</p>", vm.description.value)
    }
}
