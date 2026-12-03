package com.crowleysimon.podcasts.ui.screens.links

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.data.ChapterRepository
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
import com.crowleysimon.podcasts.testing.testSettingsStore
import com.crowleysimon.podcasts.ui.screens.episode.EpisodeViewModel
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * LinksScreen had no render test. The list is pulled out of the sanitised show
 * notes, so both the anchor text and the resolved URL are what matters.
 */
@RunWith(RobolectricTestRunner::class)
class LinksScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var settings: SettingsStore

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class NoopDownloadScheduler : DownloadScheduler {
        override fun enqueue(episodeId: String, expedited: Boolean) = Unit
        override fun cancel(episodeId: String) = Unit
    }

    private val viewModels = mutableListOf<EpisodeViewModel>()
    private var closed = 0

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
        settings = testSettingsStore(context, scope)
    }

    @After
    fun tearDown() {
        viewModels.forEach { it.viewModelScope.cancel() }
        drainMainLooperUntil { viewModels.all { it.viewModelScope.coroutineContext[Job]?.isCompleted == true } }
        runBlocking {
            viewModels.forEach { it.viewModelScope.coroutineContext[Job]?.join() }
        }
        scope.cancel()
        database.close()
    }

    private fun seedEpisode(descriptionHtml: String?) {
        runBlocking {
            val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = EPISODE_ID,
                        podcastId = podcastId,
                        guid = EPISODE_ID,
                        title = "Linked episode",
                        descriptionHtml = descriptionHtml,
                        link = null,
                        audioUrl = "https://example.com/e1.mp3",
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

    private fun showScreen() {
        val connection = PlaybackConnection(context, scope)
        val downloads = DownloadRepository(database.podcastDao(), clock, context)
        val viewModel = EpisodeViewModel(
            episodes = episodes,
            podcasts = podcasts,
            chapters = ChapterRepository(database.podcastDao(), clock),
            queue = QueueRepository(database.podcastDao(), clock),
            downloads = downloads,
            enqueuer = DownloadEnqueuer(downloads, NoopDownloadScheduler()),
            coordinator = PlaybackCoordinator(
                connection,
                QueueRepository(database.podcastDao(), clock),
                episodes,
                settings,
            ),
            connection = connection,
            storage = StorageManager(downloads, context),
            settings = settings,
            clock = clock,
        ).also { viewModels += it }
        composeRule.setContent {
            LinksScreen(episodeId = EPISODE_ID, onBack = { closed++ }, viewModel = viewModel)
        }
        composeRule.onNodeWithText(context.getString(R.string.title_links)).assertIsDisplayed()
    }

    private fun plural(id: Int, count: Int) =
        context.resources.getQuantityString(id, count, count)

    @Test
    fun `the header counts the links found`() {
        seedEpisode(
            "<p><a href=\"https://a.example/one\">First</a> and " +
                "<a href=\"https://b.example/two\">Second</a></p>",
        )
        showScreen()

        // The links are collected off the main thread, so the count is only
        // meaningful once the rows themselves are on screen.
        composeRule.waitUntilExactlyOneExists(hasText("First"), timeoutMillis = 5_000)
        composeRule.onNodeWithText(
            plural(R.plurals.links_found, 2),
            substring = true,
        ).assertIsDisplayed()
    }

    @Test
    fun `each link shows its anchor text and its url`() {
        seedEpisode(
            "<p><a href=\"https://a.example/one\">First link</a> and " +
                "<a href=\"https://b.example/two\">Second link</a></p>",
        )
        showScreen()

        composeRule.waitUntilExactlyOneExists(hasText("First link"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("First link").assertIsDisplayed()
        composeRule.onNodeWithText("https://a.example/one").assertIsDisplayed()
        composeRule.onNodeWithText("Second link").assertIsDisplayed()
        composeRule.onNodeWithText("https://b.example/two").assertIsDisplayed()
    }

    @Test
    fun `an episode with no links reports zero found`() {
        seedEpisode("<p>No links here</p>")
        showScreen()

        composeRule.waitUntilExactlyOneExists(
            hasText(plural(R.plurals.links_found, 0), substring = true),
            timeoutMillis = 5_000,
        )
    }

    @Test
    fun `the hint bar is hidden on links`() {
        seedEpisode("<p><a href=\"https://a.example/one\">First</a></p>")
        showScreen()

        composeRule.onNodeWithTag("hint-bar").assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.hint_close)).assertDoesNotExist()
    }

    private companion object {
        const val EPISODE_ID = "links-screen-episode"
    }
}
