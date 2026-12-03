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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueListItem
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
import com.crowleysimon.podcasts.testing.installFakeImageLoader
import com.crowleysimon.podcasts.testing.testSettingsStore
import com.crowleysimon.podcasts.ui.components.QueueNowPlayingRow
import com.crowleysimon.podcasts.ui.components.QueueRow
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.screens.downloads.DownloadsScreen
import com.crowleysimon.podcasts.ui.screens.downloads.DownloadsViewModel
import java.io.File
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

/**
 * Long row text used to be clipped mid-word because the labels set maxLines
 * without a TextOverflow. The Downloads title gets two lines and ellipsizes;
 * the Queue show name stays on one line and ellipsizes, including the Now
 * Playing row's show line and its two-line title.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LongRowTextEllipsisTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val composeRule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var downloads: DownloadRepository
    private lateinit var settings: SettingsStore

    private val viewModels = mutableListOf<DownloadsViewModel>()

    private class FakeScheduler : DownloadScheduler {
        override fun enqueue(episodeId: String, expedited: Boolean) = Unit
        override fun cancel(episodeId: String) = Unit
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
        downloads = DownloadRepository(database.podcastDao(), clock, context)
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
    fun `a long downloads title uses two lines and an ellipsis at 320dp`() {
        seedDownloadedEpisode()
        showDownloads(width = 320.dp)

        val layout = textLayoutFor(LONG_DOWNLOAD_TITLE)
        assertEquals("downloads title should use two lines", 2, layout.lineCount)
        assertTrue("downloads title should end in an ellipsis", layout.isLineEllipsized(1))
    }

    @Test
    fun `a long downloads title uses two lines and an ellipsis at 200dp`() {
        seedDownloadedEpisode()
        showDownloads(width = 200.dp)

        val layout = textLayoutFor(LONG_DOWNLOAD_TITLE)
        assertEquals("downloads title should use two lines", 2, layout.lineCount)
        assertTrue("downloads title should end in an ellipsis", layout.isLineEllipsized(1))
    }

    @Test
    fun `a long queue show name ellipsizes at 320dp`() {
        showQueueRow(width = 320.dp)

        val layout = textLayoutFor(LONG_SHOW_TITLE)
        assertEquals("queue show name should stay on one line", 1, layout.lineCount)
        assertTrue("queue show name should end in an ellipsis", layout.isLineEllipsized(0))
    }

    @Test
    fun `a long queue show name ellipsizes at 200dp`() {
        showQueueRow(width = 200.dp)

        val layout = textLayoutFor(LONG_SHOW_TITLE)
        assertEquals("queue show name should stay on one line", 1, layout.lineCount)
        assertTrue("queue show name should end in an ellipsis", layout.isLineEllipsized(0))
    }

    @Test
    fun `a long now playing show name ellipsizes at 320dp`() {
        showNowPlayingRow(width = 320.dp)

        val layout = textLayoutFor(LONG_SHOW_TITLE)
        assertEquals("now playing show name should stay on one line", 1, layout.lineCount)
        assertTrue("now playing show name should end in an ellipsis", layout.isLineEllipsized(0))
    }

    @Test
    fun `a long now playing row ellipsizes its show name and caps its title at 200dp`() {
        showNowPlayingRow(width = 200.dp)

        val showLayout = textLayoutFor(LONG_SHOW_TITLE)
        assertEquals("now playing show name should stay on one line", 1, showLayout.lineCount)
        assertTrue("now playing show name should end in an ellipsis", showLayout.isLineEllipsized(0))

        val titleLayout = textLayoutFor("Now playing: $LONG_DOWNLOAD_TITLE")
        assertEquals("now playing title should use two lines", 2, titleLayout.lineCount)
        assertTrue("now playing title should end in an ellipsis", titleLayout.isLineEllipsized(1))
    }

    private fun seedDownloadedEpisode() {
        runBlocking {
            val podcastId = podcasts.addPodcast(
                "Show",
                "https://example.com/feed",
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
                        title = LONG_DOWNLOAD_TITLE,
                        descriptionHtml = null,
                        link = null,
                        audioUrl = "https://example.com/$EPISODE_ID.mp3",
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
            val file = File(context.filesDir, "downloads/$podcastId/$EPISODE_ID.mp3").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(10))
            }
            downloads.markDownloaded(EPISODE_ID, file.absolutePath, 10)
        }
    }

    private fun showDownloads(width: Dp) {
        val navigator = Navigator()
        val viewModel = DownloadsViewModel(
            downloads = downloads,
            storage = StorageManager(downloads, context),
            enqueuer = DownloadEnqueuer(downloads, FakeScheduler()),
            settings = settings,
            clock = clock,
        ).also { viewModels += it }
        composeRule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(width)) {
                    DownloadsScreen(
                        navigator = navigator,
                        controller = AppController(navigator),
                        viewModel = viewModel,
                    )
                }
            }
        }
        composeRule.waitUntilExactlyOneExists(hasText(LONG_DOWNLOAD_TITLE), timeoutMillis = 5_000)
    }

    private fun showQueueRow(width: Dp) {
        composeRule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(width)) {
                    QueueRow(
                        item = QueueListItem(
                            queueId = "q1",
                            position = 0,
                            addedAt = 1_000,
                            episodeId = EPISODE_ID,
                            episodeTitle = "Episode",
                            podcastId = "p1",
                            podcastTitle = LONG_SHOW_TITLE,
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
    }

    private fun showNowPlayingRow(width: Dp) {
        composeRule.setContent {
            MaterialTheme {
                Box(modifier = Modifier.width(width)) {
                    QueueNowPlayingRow(
                        item = QueueListItem(
                            queueId = "q1",
                            position = 0,
                            addedAt = 1_000,
                            episodeId = EPISODE_ID,
                            episodeTitle = LONG_DOWNLOAD_TITLE,
                            podcastId = "p1",
                            podcastTitle = LONG_SHOW_TITLE,
                            imageUrl = null,
                            audioUrl = "https://example.com/$EPISODE_ID.mp3",
                            durationSeconds = 600,
                            playbackPositionMs = 0,
                            played = false,
                            downloadState = "NONE",
                            downloadPath = null,
                        ),
                        positionMs = 0,
                        focused = false,
                        onClick = {},
                    )
                }
            }
        }
    }

    private fun textLayoutFor(text: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(text, useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
    }

    private companion object {
        const val EPISODE_ID = "long-title-episode"
        const val LONG_DOWNLOAD_TITLE =
            "Podcast hosts are your friends: but better, longer, and far more talkative than any episode title should ever be in a downloads list"
        const val LONG_SHOW_TITLE =
            "Podnews Daily - podcast industry and podcasting news for people who love podcasts more than anything else"
    }
}
