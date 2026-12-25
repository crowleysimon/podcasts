package com.crowleysimon.podcasts.ui.screens.search

import android.content.Context
import com.crowleysimon.podcasts.testing.robots.RobotKey
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.network.PodcastSearchClient
import com.crowleysimon.podcasts.network.PodcastSearchResult
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
import com.crowleysimon.podcasts.testing.installFakeImageLoader
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.Screen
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
import com.crowleysimon.podcasts.testing.robots.SearchScreenRobot

/**
 * SearchScreen had no render test — SearchViewModelTest covers the state machine
 * only. What matters here is that local results, Apple results and the
 * subscribed marker all reach the screen and route correctly.
 */
@RunWith(RobolectricTestRunner::class)
class SearchScreenTest {
    @get:Rule
    val robot = SearchScreenRobot()

    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var navigator: Navigator
    private lateinit var controller: AppController

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private val viewModels = mutableListOf<SearchViewModel>()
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
        episodes = EpisodeRepository(database.podcastDao(), clock)
        navigator = Navigator()
        controller = AppController(navigator)
    }

    @After
    fun tearDown() {
        viewModels.forEach { it.viewModelScope.cancel() }
        drainMainLooperUntil { viewModels.all { it.viewModelScope.coroutineContext[Job]?.isCompleted == true } }
        runBlocking {
            viewModels.forEach { it.viewModelScope.coroutineContext[Job]?.join() }
        }
        database.close()
    }

    private class StubClient(var results: List<PodcastSearchResult> = emptyList()) : PodcastSearchClient {
        val calls = mutableListOf<String>()

        override suspend fun search(term: String): List<PodcastSearchResult> {
            calls += term
            return results
        }
    }

    private fun itunes(title: String, feedUrl: String, trackCount: Int? = null) = PodcastSearchResult(
        collectionId = null,
        title = title,
        author = "Itunes Author",
        feedUrl = feedUrl,
        artworkUrl = null,
        trackCount = trackCount,
        genre = "Tech",
        country = "USA",
    )

    private fun seedLocal() {
        runBlocking {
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
        }
    }

    private fun showDraftScreen(client: PodcastSearchClient, term: String): SearchViewModel {
        val viewModel = SearchViewModel(podcasts, episodes, client, clock)
            .also { viewModels += it }
        robot.setContent {
            SearchScreen(
                controller = controller,
                navigator = navigator,
                onClose = { closed++ },
                viewModel = viewModel,
            )
        }
        robot.assertTextDisplayed(context.getString(R.string.search_field_prefix))
        viewModel.setQuery(term)
        return viewModel
    }

    private fun showScreen(client: PodcastSearchClient, term: String) {
        showDraftScreen(client, term).runSearch()
    }

    private fun str(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    @Test
    fun `the prompt and the Down hint are on screen while the field holds focus`() {
        showScreen(StubClient(), "kotlin")

        robot.assertTextDisplayed(str(R.string.title_search))
        // The field owns focus, so the bar promises Down. OK would be swallowed
        // by the IME and Back would only backspace, so neither is shown.
        robot.assertTextDisplayed("Results")
        robot.assertTextAbsent(str(R.string.hint_close))
    }

    @Test
    fun downSubmitsTheDraftAndFocusesTheFirstResult() {
        val client = StubClient(listOf(itunes("Podnews Daily", "https://itunes.example/podnews")))
        showDraftScreen(client, "podnews")

        robot.assertTextDisplayed("to search")
        robot.assertTextAbsent(str(R.string.search_no_results, "podnews"))

        robot.pressDirectionDown()

        robot.waitUntil(timeoutMillis = 5_000) { client.calls == listOf("podnews") }
        robot.awaitExactText("Podnews Daily", timeoutMillis = 5_000)
        robot.assertTextInputNotFocused()
        robot.waitUntil(timeoutMillis = 5_000) {
            (robot.selectedRowCount("Podnews Daily") > 0)
        }
        robot.assertSelectedRow("Podnews Daily")
    }

    @Test
    fun noResultsRowAppearsOnlyAfterTheDraftHasRun() {
        val client = StubClient()
        showDraftScreen(client, "podnews")

        robot.assertTextAbsent(str(R.string.search_no_results, "podnews"))

        robot.pressDirectionDown()

        robot.awaitExactText(str(R.string.search_no_results, "podnews"), timeoutMillis = 5_000,)
        assertEquals(listOf("podnews"), client.calls)
    }

    @Test
    fun `a local episode result appears under its section header`() {
        seedLocal()
        showScreen(StubClient(), "kotlin")

        robot.awaitExactText("IN YOUR SUBSCRIPTIONS", timeoutMillis = 5_000)
        robot.assertTextDisplayed("Kotlin on Android")
    }

    @Test
    fun `an Apple result shows its author genre and episode count`() {
        seedLocal()
        showScreen(StubClient(listOf(itunes("Kotlin Podcast", "https://itunes.example/feed", 3))), "kotlin")

        robot.awaitExactText("APPLE PODCASTS", timeoutMillis = 5_000)
        robot.assertTextDisplayed("Kotlin Podcast")
        robot.assertTextDisplayed("Itunes Author · Tech · 3 episodes")
    }

    @Test
    fun `an already-subscribed Apple result is marked Subscribed`() {
        runBlocking {
            podcasts.addPodcast("Tech Talk", "https://example.com/feed", null, null, null, null)
        }
        showScreen(StubClient(listOf(itunes("Tech Talk", "https://example.com/feed"))), "tech")

        robot.awaitExactText(str(R.string.search_subscribed), timeoutMillis = 5_000)
    }

    @Test
    fun `opening a local episode pushes the episode screen`() {
        seedLocal()
        showScreen(StubClient(), "kotlin")
        robot.awaitExactText("Kotlin on Android", timeoutMillis = 5_000)

        robot.clickText("Kotlin on Android")

        assertEquals(Screen.Episode("e1"), navigator.current)
    }

    @Test
    fun `leaving the field hides the hint bar`() {
        showScreen(StubClient(), "kotlin")

        // Once Down hands focus to the results list, OK and Back are
        // self-evident, so the hint bar hides its dock.
        robot.pressDirectionDown()
        robot.assertTagAbsent("hint-bar")
        robot.assertTextAbsent(str(R.string.hint_close))
    }
}
