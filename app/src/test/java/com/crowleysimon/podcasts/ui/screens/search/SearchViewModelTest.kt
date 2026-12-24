package com.crowleysimon.podcasts.ui.screens.search

import androidx.lifecycle.viewModelScope
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.network.PodcastSearchClient
import com.crowleysimon.podcasts.network.PodcastSearchResult
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SearchViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class FakeSearchClient : PodcastSearchClient {
        var results: List<PodcastSearchResult> = emptyList()
        var failure: Throwable? = null

        override suspend fun search(term: String): List<PodcastSearchResult> {
            failure?.let { throw it }
            return results
        }
    }

    private class GatedSearchClient : PodcastSearchClient {
        private val gates = mutableMapOf<String, CompletableDeferred<List<PodcastSearchResult>>>()

        override suspend fun search(term: String): List<PodcastSearchResult> =
            gates.getOrPut(term) { CompletableDeferred() }.await()

        fun complete(term: String, results: List<PodcastSearchResult>) {
            gates.getOrPut(term) { CompletableDeferred() }.complete(results)
        }
    }

    private fun itunesResult(title: String) = PodcastSearchResult(
        collectionId = null,
        title = title,
        author = null,
        feedUrl = "https://itunes.example/$title",
        artworkUrl = null,
        trackCount = null,
        genre = null,
        country = null,
    )

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
    }

    private val viewModels = mutableListOf<SearchViewModel>()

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

    private fun viewModel(
        client: PodcastSearchClient,
        log: com.crowleysimon.podcasts.diagnostics.DiagnosticLog = com.crowleysimon.podcasts.diagnostics.DiagnosticLog.NoOp,
    ) = SearchViewModel(podcasts, episodes, client, clock, log).also { viewModels += it }

    private suspend fun seedLocal() {
        val podcastId = podcasts.addPodcast("Tech Talk", "https://example.com/feed", null, null, null, null)
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = "e1",
                    podcastId = podcastId,
                    guid = "e1",
                    title = "Kotlin on Android",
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

    @Test
    fun `search finds local episodes and shows and itunes results`() = runTest {
        seedLocal()
        val client = FakeSearchClient().apply {
            results = listOf(
                PodcastSearchResult(
                    collectionId = 9,
                    title = "Kotlin Podcast",
                    author = "Author",
                    feedUrl = "https://itunes.example/feed",
                    artworkUrl = null,
                    trackCount = 10,
                    genre = "Tech",
                    country = "USA",
                ),
            )
        }
        val vm = viewModel(client)

        vm.setQuery("kotlin")
        vm.runSearch()
        kotlinx.coroutines.delay(50)

        val items = vm.items.value
        assertTrue(items.any { it is SearchItem.EpisodeResult && it.item.episode.id == "e1" })
        assertTrue(items.any { it is SearchItem.ItunesResult && it.result.title == "Kotlin Podcast" })
    }

    @Test
    fun `itunes failure keeps the local section and flags the error`() = runTest {
        seedLocal()
        val client = FakeSearchClient().apply { failure = IllegalStateException("boom") }
        val log = com.crowleysimon.podcasts.testing.RecordingLog()
        val vm = viewModel(client, log)

        vm.setQuery("kotlin")
        vm.runSearch()
        kotlinx.coroutines.delay(50)

        assertTrue(vm.items.value.any { it is SearchItem.EpisodeResult })
        assertTrue(vm.items.value.any { it is SearchItem.Retry })
        assertEquals(true, vm.error.value)
        val text = log.read()
        assertTrue("query missing from:\n$text", text.contains("kotlin"))
        assertTrue("cause missing from:\n$text", text.contains("boom"))
    }

    @Test
    fun `subscribed itunes results are marked`() = runTest {
        val podcastId = podcasts.addPodcast("Tech Talk", "https://example.com/feed", null, null, null, null)
        val client = FakeSearchClient().apply {
            results = listOf(
                PodcastSearchResult(
                    collectionId = 1,
                    title = "Tech Talk",
                    author = null,
                    feedUrl = "https://example.com/feed",
                    artworkUrl = null,
                    trackCount = null,
                    genre = null,
                    country = null,
                ),
            )
        }
        val vm = viewModel(client)

        vm.setQuery("tech")
        vm.runSearch()
        kotlinx.coroutines.delay(50)

        val result = vm.items.value.filterIsInstance<SearchItem.ItunesResult>().single()
        assertEquals(podcastId, result.subscribedPodcastId)
    }

    @Test
    fun `duplicate itunes feed urls are collapsed to one result`() = runTest {
        val client = FakeSearchClient().apply {
            results = listOf(itunesResult("Podnews Daily"), itunesResult("Podnews Daily"))
        }
        val vm = viewModel(client)

        vm.setQuery("podnews")
        vm.runSearch()
        advanceUntilIdle()

        val results = vm.items.value.filterIsInstance<SearchItem.ItunesResult>()
        assertEquals(1, results.size)
    }

    @Test
    fun `an older search response cannot overwrite a newer one`() = runTest {
        val client = GatedSearchClient()
        val vm = viewModel(client)

        vm.setQuery("slow")
        vm.runSearch()
        vm.setQuery("fast")
        vm.runSearch()

        client.complete("fast", listOf(itunesResult("Fast")))
        advanceUntilIdle()
        client.complete("slow", listOf(itunesResult("Slow")))
        advanceUntilIdle()

        val titles = vm.items.value.filterIsInstance<SearchItem.ItunesResult>().map { it.result.title }
        assertEquals(listOf("Fast"), titles)
    }

    @Test
    fun `starting a new search clears the previous itunes results`() = runTest {
        val client = GatedSearchClient()
        val vm = viewModel(client)

        vm.setQuery("first")
        vm.runSearch()
        client.complete("first", listOf(itunesResult("First")))
        advanceUntilIdle()
        assertTrue(vm.items.value.any { it is SearchItem.ItunesResult })

        vm.setQuery("second")
        vm.runSearch()
        advanceUntilIdle()

        assertTrue(vm.items.value.none { it is SearchItem.ItunesResult })
    }
}
