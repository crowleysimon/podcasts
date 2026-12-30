package com.crowleysimon.podcasts.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.ChapterRepository
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastWithCounts
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueListItem
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.feed.FeedDiscovery
import com.crowleysimon.podcasts.feed.FeedParser
import com.crowleysimon.podcasts.feed.ParsedPodcast
import com.crowleysimon.podcasts.network.FeedFetcher
import com.crowleysimon.podcasts.network.FetchResult
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.FakeRefresher
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
import com.crowleysimon.podcasts.testing.installFakeImageLoader
import com.crowleysimon.podcasts.testing.testSettingsStore
import com.crowleysimon.podcasts.ui.components.PodcastRow
import com.crowleysimon.podcasts.ui.components.QueueRow
import com.crowleysimon.podcasts.ui.nav.PreviewArgs
import com.crowleysimon.podcasts.ui.screens.episode.EpisodeViewModel
import com.crowleysimon.podcasts.ui.screens.links.LinksScreen
import com.crowleysimon.podcasts.ui.screens.preview.PreviewScreen
import com.crowleysimon.podcasts.ui.screens.preview.PreviewViewModel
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RowTextEllipsisTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val composeRule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var settings: SettingsStore

    private val viewModels = mutableListOf<ViewModel>()

    private class NoopDownloadScheduler : DownloadScheduler {
        override fun enqueue(episodeId: String, expedited: Boolean) = Unit
        override fun cancel(episodeId: String) = Unit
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

    @Test
    fun podcastRowEllipsizesLongTitleAuthorAndError() {
        composeRule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(200.dp)) {
                    PodcastRow(
                        item = PodcastWithCounts(
                            podcast = PodcastEntity(
                                id = "p1",
                                title = LONG_TITLE,
                                author = LONG_AUTHOR,
                                descriptionHtml = null,
                                imageUrl = null,
                                feedUrl = "https://example.com/feed",
                                siteUrl = null,
                                lastFetchedAt = 1_000,
                                lastResult = "error",
                                etag = null,
                                lastModified = null,
                                errorMessage = LONG_ERROR,
                                createdAt = 1_000,
                                updatedAt = 1_000,
                            ),
                            unplayedCount = 0,
                            downloadedBytes = 0,
                        ),
                        focused = false,
                        onClick = {},
                    )
                }
            }
        }

        val titleLayout = textLayoutFor(LONG_TITLE)
        assertEquals("podcast title should cap at two lines", 2, titleLayout.lineCount)
        assertTrue(
            "podcast title should ellipsize",
            titleLayout.isLineEllipsized(titleLayout.lineCount - 1),
        )

        val authorLayout = textLayoutFor(LONG_AUTHOR)
        assertEquals("podcast author should stay on one line", 1, authorLayout.lineCount)
        assertTrue(
            "podcast author should ellipsize",
            authorLayout.isLineEllipsized(authorLayout.lineCount - 1),
        )

        val errorLayout = textLayoutFor(LONG_ERROR)
        assertEquals("podcast error should cap at two lines", 2, errorLayout.lineCount)
        assertTrue(
            "podcast error should ellipsize",
            errorLayout.isLineEllipsized(errorLayout.lineCount - 1),
        )
    }

    @Test
    fun queueRowEllipsizesLongEpisodeTitle() {
        composeRule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(200.dp)) {
                    QueueRow(
                        item = QueueListItem(
                            queueId = "q1",
                            position = 0,
                            addedAt = 1_000,
                            episodeId = EPISODE_ID,
                            episodeTitle = LONG_EPISODE_TITLE,
                            podcastId = "p1",
                            podcastTitle = "Show",
                            imageUrl = null,
                            audioUrl = "https://example.com/$EPISODE_ID.mp3",
                            durationSeconds = 600,
                            playbackPositionMs = 0,
                            played = false,
                            downloadState = "NONE",
                            downloadPath = null,
                        ),
                        focused = false,
                        onClick = {},
                    )
                }
            }
        }

        val titleLayout = textLayoutFor(LONG_EPISODE_TITLE)
        assertEquals("queue episode title should cap at two lines", 2, titleLayout.lineCount)
        assertTrue(
            "queue episode title should ellipsize",
            titleLayout.isLineEllipsized(titleLayout.lineCount - 1),
        )
    }

    @Test
    fun linksScreenEllipsizesLongLinkTextAndUrl() {
        runBlocking {
            val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = EPISODE_ID,
                        podcastId = podcastId,
                        guid = EPISODE_ID,
                        title = "Linked episode",
                        descriptionHtml = "<p><a href=\"$LONG_LINK_URL\">$LONG_LINK_TEXT</a></p>",
                        link = null,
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
        }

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
            MaterialTheme {
                Box(modifier = Modifier.width(200.dp)) {
                    LinksScreen(episodeId = EPISODE_ID, onBack = {}, viewModel = viewModel)
                }
            }
        }

        composeRule.waitUntilExactlyOneExists(hasText(LONG_LINK_TEXT), timeoutMillis = 5_000)

        val textLayout = textLayoutFor(LONG_LINK_TEXT)
        assertEquals("link text should stay on one line", 1, textLayout.lineCount)
        assertTrue(
            "link text should ellipsize",
            textLayout.isLineEllipsized(textLayout.lineCount - 1),
        )

        val urlLayout = textLayoutFor(LONG_LINK_URL)
        assertEquals("link url should stay on one line", 1, urlLayout.lineCount)
        assertTrue(
            "link url should ellipsize",
            urlLayout.isLineEllipsized(urlLayout.lineCount - 1),
        )
    }

    @Test
    fun previewScreenEllipsizesLongTitleAndDescription() {
        val viewModel = PreviewViewModel(
            podcasts,
            FeedDiscovery(FailingFetcher(), StaticParser()),
            FakeRefresher(),
        ).also { viewModels += it }

        composeRule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(200.dp)) {
                    PreviewScreen(
                        args = PreviewArgs(
                            feedUrl = "https://example.com/feed",
                            title = LONG_TITLE,
                            parsed = ParsedPodcast(
                                title = LONG_TITLE,
                                author = "Author",
                                descriptionHtml = "<p>$LONG_DESCRIPTION</p>",
                                imageUrl = null,
                                siteUrl = "https://example.com",
                                episodes = emptyList(),
                            ),
                        ),
                        onOpenShow = {},
                        onBack = {},
                        viewModel = viewModel,
                    )
                }
            }
        }

        composeRule.waitUntilExactlyOneExists(
            hasText(LONG_DESCRIPTION, substring = true),
            timeoutMillis = 5_000,
        )

        val titleLayout = textLayoutFor(LONG_TITLE)
        assertEquals("preview title should cap at two lines", 2, titleLayout.lineCount)
        assertTrue(
            "preview title should ellipsize",
            titleLayout.isLineEllipsized(titleLayout.lineCount - 1),
        )

        val descriptionLayout = textLayoutFor(LONG_DESCRIPTION, substring = true)
        assertEquals("preview description should cap at four lines", 4, descriptionLayout.lineCount)
        assertTrue(
            "preview description should ellipsize",
            descriptionLayout.isLineEllipsized(descriptionLayout.lineCount - 1),
        )
    }

    private fun textLayoutFor(text: String, substring: Boolean = false): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(text, substring = substring, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    private companion object {
        const val EPISODE_ID = "ellipsis-episode"
        const val LONG_TITLE =
            "An extraordinarily long podcast title that comfortably exceeds two full lines inside a narrow row container"
        const val LONG_AUTHOR =
            "A remarkably verbose podcast network and production collective name that overflows a single line"
        const val LONG_ERROR =
            "HTTP 503 Service Unavailable while refreshing the remote podcast feed from the upstream origin server after multiple retries"
        const val LONG_EPISODE_TITLE =
            "Episode 42: A very long episode title that definitely wraps past two lines in a narrow queue row layout"
        const val LONG_LINK_TEXT =
            "Read the complete show notes, transcript, and referenced engineering articles from this episode"
        const val LONG_LINK_URL =
            "https://example.com/podcasts/episodes/2026/very-long-slug-for-testing-single-line-ellipsis-behaviour"
        const val LONG_DESCRIPTION =
            "This is a very long podcast show description that spans well beyond four lines when constrained to a narrow two hundred dp viewport. " +
                "It includes plenty of extra words, clauses, and sentences so that the Compose text layout is guaranteed to hit its four-line limit " +
                "and render a trailing ellipsis rather than hard-clipping the final word on screen."
    }
}
