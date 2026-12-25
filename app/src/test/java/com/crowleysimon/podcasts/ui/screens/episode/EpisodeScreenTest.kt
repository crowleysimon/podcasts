package com.crowleysimon.podcasts.ui.screens.episode

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import com.crowleysimon.podcasts.testing.robots.RobotKey
import androidx.compose.ui.unit.width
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
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.Screen
import com.crowleysimon.podcasts.ui.theme.PodcastsTheme
import com.crowleysimon.podcasts.ui.theme.podcastsColorScheme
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import com.crowleysimon.podcasts.testing.robots.EpisodeScreenRobot

/**
 * EpisodeScreen had no render test. It is the hub for every per-episode action,
 * so the action list, the chapter rows and the show notes all have to render.
 */
@RunWith(RobolectricTestRunner::class)
class EpisodeScreenTest {
    @get:Rule
    val robot = EpisodeScreenRobot()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var chapters: ChapterRepository
    private lateinit var settings: SettingsStore
    private lateinit var navigator: Navigator
    private lateinit var controller: AppController

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class NoopDownloadScheduler : DownloadScheduler {
        override fun enqueue(episodeId: String, expedited: Boolean) = Unit
        override fun cancel(episodeId: String) = Unit
    }

    private class FixedConnection(
        context: Context,
        scope: CoroutineScope,
        state: PlayerState,
    ) : PlaybackConnection(context, scope) {
        override val state: StateFlow<PlayerState> = MutableStateFlow(state)
    }

    private val viewModels = mutableListOf<EpisodeViewModel>()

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
        scope.cancel()
        database.close()
    }

    private fun seedEpisode(
        title: String = EPISODE_TITLE,
        descriptionHtml: String? = null,
        played: Boolean = false,
        link: String? = "https://example.com/e1",
        season: Int? = null,
        episodeNumber: Int? = null,
        withChapters: Boolean = true,
    ) {
        runBlocking {
            val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = EPISODE_ID,
                        podcastId = podcastId,
                        guid = EPISODE_ID,
                        title = title,
                        descriptionHtml = descriptionHtml,
                        link = link,
                        audioUrl = "https://example.com/e1.mp3",
                        audioLengthBytes = null,
                        audioMimeType = null,
                        durationSeconds = 600,
                        publishedAt = clock.millis() - 2 * 60 * 60 * 1000,
                        imageUrl = null,
                        seasonNumber = season,
                        episodeNumber = episodeNumber,
                        chaptersUrl = null,
                        played = played,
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
            if (withChapters) {
                chapters.replace(
                    EPISODE_ID,
                    listOf(ParsedChapter(0, "Cold open", null), ParsedChapter(65_000, "Main topic", null)),
                    ChapterRefresher.CHAPTER_SOURCE,
                )
            }
        }
    }

    private fun showScreen(
        playing: Boolean = false,
        positionMs: Long = 0,
        title: String = EPISODE_TITLE,
        width: Dp? = null,
    ) {
        val connection = FixedConnection(
            context,
            scope,
            PlayerState(
                currentEpisodeId = EPISODE_ID,
                isPlaying = playing,
                positionMs = positionMs,
                durationMs = 600_000,
            ),
        )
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
        robot.setContent {
            PodcastsTheme(darkTheme = false) {
                if (width == null) {
                    EpisodeScreen(
                        episodeId = EPISODE_ID,
                        navigator = navigator,
                        controller = controller,
                        viewModel = viewModel,
                    )
                } else {
                    Box(modifier = with(robot) { Modifier.strictWidth(width) }) {
                        EpisodeScreen(
                            episodeId = EPISODE_ID,
                            navigator = navigator,
                            controller = controller,
                            viewModel = viewModel,
                        )
                    }
                }
            }
        }
        robot.awaitExactText(title, timeoutMillis = 5_000)
    }

    private fun str(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    @Test
    fun `the header carries the episode title and its show`() {
        seedEpisode()
        showScreen()

        robot.assertTextDisplayed(EPISODE_TITLE)
        robot.assertTextDisplayed("Show", substring = true)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aLongEpisodeTitleUsesTheWholeHeaderAtTheBindingWidth() {
        seedEpisode(title = LONG_EPISODE_TITLE)
        showScreen(title = LONG_EPISODE_TITLE, width = 200.dp)

        val title = robot.textBounds(LONG_EPISODE_TITLE)
        // 200 dp row, 12 dp side padding = 176 dp of header content.
        assertTrue(
            "episode title only used ${title.width} of the 176 dp header",
            title.width >= (200.dp - 24.dp) * 0.9f,
        )
        assertEquals("episode title should wrap onto two lines", 2, robot.textLayoutFor(LONG_EPISODE_TITLE).lineCount)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aLongEpisodeTitleIsNotEllipsizedAtTheEpisodeScreenshotWidth() {
        seedEpisode(title = LONG_EPISODE_TITLE)
        showScreen(title = LONG_EPISODE_TITLE, width = 320.dp)

        val layout = robot.textLayoutFor(LONG_EPISODE_TITLE)
        assertEquals("episode title should wrap onto two lines", 2, layout.lineCount)
        assertFalse("episode title was ellipsized at 320 dp", layout.hasVisualOverflow)
    }


    @Test
    fun `the numbered actions are the ones the episode supports`() {
        seedEpisode()
        showScreen()

        // Not playing, not queued, not downloaded, not played, has a link:
        // play, queue, download, mark, share, move to top, page.
        listOf(
            "1 " + str(R.string.episode_action_play),
            "2 " + str(R.string.episode_action_add_to_queue),
            "3 " + str(R.string.episode_download_download),
            "4 " + str(R.string.episode_action_mark_played),
            "5 " + str(R.string.action_share_episode),
            "6 " + str(R.string.episode_action_move_to_top),
            "7 " + str(R.string.action_open_episode_page),
        ).forEach { robot.pressDownUntilRowDisplayed(it) }
    }

    @Test
    fun `a playing episode shows Pause and drops the queue and top rows`() {
        seedEpisode()
        showScreen(playing = true)

        robot.assertTextDisplayed("1 " + str(R.string.episode_action_pause))
        robot.assertTextAbsent(str(R.string.episode_action_add_to_queue),
            substring = true,)
        robot.assertTextAbsent(str(R.string.episode_action_move_to_top),
            substring = true,)
    }

    @Test
    fun `a played episode offers mark unplayed and an episode with no link has no page row`() {
        seedEpisode(played = true, link = null)
        showScreen()

        robot.pressDownUntilRowDisplayed("4 " + str(R.string.episode_action_mark_unplayed))
        robot.assertTextAbsent(str(R.string.action_open_episode_page),
            substring = true,)
    }

    @Test
    fun `chapters are listed and numbered`() {
        seedEpisode()
        showScreen()

        robot.pressDownUntilRowDisplayed("1. Cold open")
        robot.pressDownUntilRowDisplayed("2. Main topic")
    }

    @Test
    fun `show notes render under a header and the link count is in the actions`() {
        seedEpisode(
            descriptionHtml = "<p>Show notes body</p><a href=\"https://good.example/page\">good</a>",
        )
        showScreen()

        // SectionHeader uppercases its title.
        robot.pressDownUntilRowDisplayed(str(R.string.episode_show_notes).uppercase())
        robot.pressDownUntilRowDisplayed("Show notes body")
        robot.pressDownUntilRowDisplayed("7 " + str(R.string.episode_action_links, 1))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun notesBlocksShowExactlyOneFocusRingAsDownMovesThroughThem() {
        seedEpisode(
            descriptionHtml = "<p>First note line</p><p>Second note line</p>",
            withChapters = false,
        )
        showScreen()

        assertExactlyOneSelected("1 " + str(R.string.episode_action_play))
        repeat(6) { pressDown() }
        assertExactlyOneSelected("7 " + str(R.string.action_open_episode_page))
        // Notes are parsed off the episode flow; wait for them before stepping
        // past the last action, so the next Down lands on the first block.
        robot.awaitExactText("First note line", timeoutMillis = 5_000)

        pressDown()
        assertExactlyOneSelected("First note line")
        assertFocusRingAndFill("First note line")

        pressDown()
        assertExactlyOneSelected("Second note line")
        assertFocusRingAndFill("Second note line")
    }

    @Test
    fun `the hint bar exposes the player`() {
        seedEpisode()
        showScreen()

        robot.assertTextAbsent("OK")
        robot.assertTextDisplayed(str(R.string.hint_player))
        robot.assertTextDisplayed(str(R.string.hint_play_pause))
        robot.clickText(str(R.string.hint_player))

        assertEquals(Screen.NowPlaying, navigator.current)
    }

    private fun pressDown() {
        robot.pressDirectionDown()
        robot.waitForIdle()
    }

    private fun assertExactlyOneSelected(text: String) {
        robot.waitUntil(timeoutMillis = 5_000) {
            robot.selectedNodeCount() == 1 &&
                (robot.selectedRowCount(text, substring = true) > 0)
        }
        robot.assertSelectedNodeCount(1)
        robot.assertSelectedRow(text, substring = true)
    }

    private fun assertFocusRingAndFill(text: String) = robot.assertFocusRingAndFill(text)

    private companion object {
        const val EPISODE_ID = "episode-screen-episode"
        const val EPISODE_TITLE = "Episode screen episode"
        const val LONG_EPISODE_TITLE = "PAVE Studios shows head to Disney+ and Hulu"
    }
}
