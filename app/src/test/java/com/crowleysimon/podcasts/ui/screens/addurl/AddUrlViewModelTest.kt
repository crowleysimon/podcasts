package com.crowleysimon.podcasts.ui.screens.addurl

import androidx.lifecycle.viewModelScope
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.feed.DiscoveredFeed
import com.crowleysimon.podcasts.feed.FeedDiscovery
import com.crowleysimon.podcasts.feed.FeedParser
import com.crowleysimon.podcasts.feed.ParsedPodcast
import com.crowleysimon.podcasts.network.FeedFetcher
import com.crowleysimon.podcasts.network.FetchResult
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AddUrlViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class FakeFetcher(private val body: String?) : FeedFetcher {
        override suspend fun fetch(url: String, etag: String?, lastModified: String?): FetchResult =
            if (body == null) FetchResult(500, null, null, null) else FetchResult(200, body, null, null)
    }

    private class FakeParser : FeedParser {
        override suspend fun parse(xml: String): ParsedPodcast = ParsedPodcast(
            title = "Parsed Show",
            author = "Author",
            descriptionHtml = "<p>About</p>",
            imageUrl = "https://example.com/cover.jpg",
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

    private val viewModels = mutableListOf<AddUrlViewModel>()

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

    private fun viewModel(body: String? = "<rss/>"): AddUrlViewModel =
        AddUrlViewModel(FeedDiscovery(FakeFetcher(body), FakeParser()), podcasts).also { viewModels += it }

    @Test
    fun `non-https urls are rejected`() = runTest {
        val vm = viewModel()
        vm.setUrl("http://example.com/feed")
        vm.submit()

        assertEquals(AddUrlStatus.HttpsRequired, vm.status.value)
        assertNull(vm.previewArgs.value)
    }

    @Test
    fun `a valid feed produces preview args and clears the status`() = runTest {
        val vm = viewModel()
        vm.setUrl("https://example.com/feed")
        vm.submit()
        kotlinx.coroutines.delay(50)

        val args = vm.previewArgs.value!!
        assertEquals("https://example.com/feed", args.feedUrl)
        assertEquals("Parsed Show", args.title)
        assertEquals("<p>About</p>", args.parsed?.descriptionHtml)
        assertNull(vm.status.value)
    }

    @Test
    fun `a fetch in flight reports progress`() = runTest {
        val gate = CompletableDeferred<Unit>()
        val fetcher = object : FeedFetcher {
            override suspend fun fetch(
                url: String,
                etag: String?,
                lastModified: String?,
            ): FetchResult {
                gate.await()
                return FetchResult(200, "<rss/>", null, null)
            }
        }
        val vm = AddUrlViewModel(FeedDiscovery(fetcher, FakeParser()), podcasts)
        vm.setUrl("https://example.com/feed")
        vm.submit()

        assertEquals(AddUrlStatus.Fetching, vm.status.value)
        gate.complete(Unit)
        advanceUntilIdle()
        assertNull(vm.status.value)
    }

    @Test
    fun `an already-subscribed feed is flagged`() = runTest {
        val podcastId = podcasts.addPodcast("Existing", "https://example.com/feed", null, null, null, null)
        val vm = viewModel()
        vm.setUrl("https://example.com/feed")
        vm.submit()
        kotlinx.coroutines.delay(50)

        assertEquals(podcastId, vm.existingPodcastId.value)
    }

    @Test
    fun `a failing fetch reports the error`() = runTest {
        val vm = viewModel(body = null)
        vm.setUrl("https://example.com/feed")
        vm.submit()
        kotlinx.coroutines.delay(50)

        assertEquals(AddUrlStatus.LoadFailed, vm.status.value)
    }
}
