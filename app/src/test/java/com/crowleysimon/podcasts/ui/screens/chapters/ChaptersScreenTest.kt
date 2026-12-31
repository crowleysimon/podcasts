package com.crowleysimon.podcasts.ui.screens.chapters

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.data.ChapterRepository
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.ParsedChapter
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.feed.ChapterRefresher
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
import com.crowleysimon.podcasts.testing.testSettingsStore
import com.crowleysimon.podcasts.ui.format.Formatters
import com.crowleysimon.podcasts.ui.screens.episode.EpisodeViewModel
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * ChaptersScreen had no render test. The chapter list is the seek UI, so both
 * the titles and which row is marked current are what a user actually sees.
 */
@RunWith(RobolectricTestRunner::class)
class ChaptersScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var chapters: ChapterRepository
    private lateinit var settings: SettingsStore

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class NoopDownloadScheduler : DownloadScheduler {
        override fun enqueue(episodeId: String, expedited: Boolean) = Unit
        override fun cancel(episodeId: String) = Unit
    }

    /** Reports a fixed position so the "current" chapter marker is deterministic. */
    private class FixedConnection(
        context: Context,
        scope: CoroutineScope,
        initial: PlayerState,
    ) : PlaybackConnection(context, scope) {
        override val state: StateFlow<PlayerState> = MutableStateFlow(initial)
    }

    private val viewModels = mutableListOf<EpisodeViewModel>()
    private val connections = mutableListOf<FixedConnection>()
    private var closed = 0
    private var seeks = 0

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
        chapters = ChapterRepository(database.podcastDao(), clock)
        settings = testSettingsStore(context, scope)
    }

    @After
    fun tearDown() {
        viewModels.forEach { it.viewModelScope.cancel() }
        connections.forEach { it.release() }
        scope.cancel()
        drainMainLooperUntil { viewModels.all { it.viewModelScope.coroutineContext[Job]?.isCompleted == true } }
        runBlocking {
            viewModels.forEach { it.viewModelScope.coroutineContext[Job]?.join() }
        }
        database.close()
    }

    private fun seedEpisode() {
        runBlocking {
            val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = EPISODE_ID,
                        podcastId = podcastId,
                        guid = EPISODE_ID,
                        title = "Chaptered episode",
                        descriptionHtml = null,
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
            chapters.replace(
                EPISODE_ID,
                listOf(
                    ParsedChapter(0, "Cold open", null),
                    ParsedChapter(65_000, "Main topic", null),
                    ParsedChapter(320_000, "Wrap up", null),
                ),
                ChapterRefresher.CHAPTER_SOURCE,
            )
        }
    }

    private fun showScreen(positionMs: Long = 0) {
        val connection = FixedConnection(
            context,
            scope,
            PlayerState(
                currentEpisodeId = EPISODE_ID,
                positionMs = positionMs,
                durationMs = 600_000,
            ),
        ).also { connections += it }
        val downloads = DownloadRepository(database.podcastDao(), clock, context)
        val viewModel = EpisodeViewModel(
            episodes = episodes,
            podcasts = podcasts,
            chapters = chapters,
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
            ChaptersScreen(
                episodeId = EPISODE_ID,
                onBack = { closed++ },
                onSeek = { seeks++ },
                viewModel = viewModel,
            )
        }
        composeRule.waitUntilExactlyOneExists(hasText("Cold open"), timeoutMillis = 5_000)
    }

    private fun str(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    @Test
    fun `every chapter is listed with its title and offset`() {
        seedEpisode()
        showScreen()

        composeRule.onNodeWithText(str(R.string.title_chapters)).assertIsDisplayed()
        listOf("Cold open", "Main topic", "Wrap up").forEach { title ->
            composeRule.onNodeWithText(title).assertIsDisplayed()
        }
        composeRule.onNodeWithText(Formatters.duration(65)).assertIsDisplayed()
        composeRule.onNodeWithText(Formatters.duration(320)).assertIsDisplayed()
    }

    @Test
    fun `the header names the chapter source`() {
        seedEpisode()
        showScreen()

        composeRule.onNodeWithText(str(R.string.chapters_source_podcasting), substring = true)
            .assertIsDisplayed()
    }

    @Test
    fun `exactly one chapter is marked current once playback has started`() {
        seedEpisode()
        // 100s in: past "Cold open" (0s) and "Main topic" (65s), not yet "Wrap up" (320s).
        showScreen(positionMs = 100_000)

        assertEquals(
            1,
            composeRule.onAllNodes(hasTestTag("chapter-current-marker"), useUnmergedTree = true).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun `an episode with no chapters renders the header and the hint bar only`() {
        runBlocking {
            val podcastId = podcasts.addPodcast("Bare Show", "https://example.com/bare", null, null, null, null)
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = "bare",
                        podcastId = podcastId,
                        guid = "bare",
                        title = "No chapters",
                        descriptionHtml = null,
                        link = null,
                        audioUrl = "https://example.com/bare.mp3",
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
        val downloads = DownloadRepository(database.podcastDao(), clock, context)
        val connection = FixedConnection(context, scope, PlayerState(currentEpisodeId = "bare"))
            .also { connections += it }
        val viewModel = EpisodeViewModel(
            episodes = episodes,
            podcasts = podcasts,
            chapters = chapters,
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
            ChaptersScreen(episodeId = "bare", onBack = {}, onSeek = {}, viewModel = viewModel)
        }

        composeRule.waitUntilExactlyOneExists(
            hasText(str(R.string.title_chapters)),
            timeoutMillis = 5_000,
        )
        composeRule.onNodeWithText("Cold open").assertDoesNotExist()
        assertEquals(
            0,
            composeRule.onAllNodes(hasTestTag("chapter-current-marker"), useUnmergedTree = true).fetchSemanticsNodes().size,
        )
    }

    @Test
    fun `the hint bar is hidden on chapters`() {
        seedEpisode()
        showScreen()

        composeRule.onNodeWithTag("hint-bar").assertDoesNotExist()
        composeRule.onNodeWithText(str(R.string.hint_seek)).assertDoesNotExist()
        composeRule.onNodeWithText(str(R.string.hint_close)).assertDoesNotExist()
    }

    @Test
    fun `OK on the first row seeks`() {
        seedEpisode()
        showScreen()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        assertEquals(1, seeks)
    }

    private companion object {
        const val EPISODE_ID = "chapters-screen-episode"
    }
}
