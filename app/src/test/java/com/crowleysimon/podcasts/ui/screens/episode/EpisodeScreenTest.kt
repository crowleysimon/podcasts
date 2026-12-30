package com.crowleysimon.podcasts.ui.screens.episode

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
import com.crowleysimon.podcasts.testing.pressDownUntilRowDisplayed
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

/**
 * EpisodeScreen had no render test. It is the hub for every per-episode action,
 * so the action list, the chapter rows and the show notes all have to render.
 */
@RunWith(RobolectricTestRunner::class)
class EpisodeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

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
        composeRule.setContent {
            PodcastsTheme(darkTheme = false) {
                if (width == null) {
                    EpisodeScreen(
                        episodeId = EPISODE_ID,
                        navigator = navigator,
                        controller = controller,
                        viewModel = viewModel,
                    )
                } else {
                    Box(modifier = Modifier.width(width)) {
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
        composeRule.waitUntilExactlyOneExists(hasText(title), timeoutMillis = 5_000)
    }

    private fun str(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    @Test
    fun `the header carries the episode title and its show`() {
        seedEpisode()
        showScreen()

        composeRule.onNodeWithText(EPISODE_TITLE).assertIsDisplayed()
        composeRule.onNodeWithText("Show", substring = true).assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aLongEpisodeTitleUsesTheWholeHeaderAtTheBindingWidth() {
        seedEpisode(title = LONG_EPISODE_TITLE)
        showScreen(title = LONG_EPISODE_TITLE, width = 200.dp)

        val title = composeRule.onNodeWithText(LONG_EPISODE_TITLE).getUnclippedBoundsInRoot()
        // 200 dp row, 12 dp side padding = 176 dp of header content.
        assertTrue(
            "episode title only used ${title.width} of the 176 dp header",
            title.width >= (200.dp - 24.dp) * 0.9f,
        )
        assertEquals("episode title should wrap onto two lines", 2, textLayoutFor(LONG_EPISODE_TITLE).lineCount)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aLongEpisodeTitleIsNotEllipsizedAtTheEpisodeScreenshotWidth() {
        seedEpisode(title = LONG_EPISODE_TITLE)
        showScreen(title = LONG_EPISODE_TITLE, width = 320.dp)

        val layout = textLayoutFor(LONG_EPISODE_TITLE)
        assertEquals("episode title should wrap onto two lines", 2, layout.lineCount)
        assertFalse("episode title was ellipsized at 320 dp", layout.hasVisualOverflow)
    }

    private fun textLayoutFor(text: String): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(text)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single()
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
        ).forEach { composeRule.pressDownUntilRowDisplayed(it) }
    }

    @Test
    fun `a playing episode shows Pause and drops the queue and top rows`() {
        seedEpisode()
        showScreen(playing = true)

        composeRule.onNodeWithText("1 " + str(R.string.episode_action_pause)).assertIsDisplayed()
        composeRule.onNodeWithText(
            str(R.string.episode_action_add_to_queue),
            substring = true,
        ).assertDoesNotExist()
        composeRule.onNodeWithText(
            str(R.string.episode_action_move_to_top),
            substring = true,
        ).assertDoesNotExist()
    }

    @Test
    fun `a played episode offers mark unplayed and an episode with no link has no page row`() {
        seedEpisode(played = true, link = null)
        showScreen()

        composeRule.pressDownUntilRowDisplayed("4 " + str(R.string.episode_action_mark_unplayed))
        composeRule.onNodeWithText(
            str(R.string.action_open_episode_page),
            substring = true,
        ).assertDoesNotExist()
    }

    @Test
    fun `chapters are listed and numbered`() {
        seedEpisode()
        showScreen()

        composeRule.pressDownUntilRowDisplayed("1. Cold open")
        composeRule.pressDownUntilRowDisplayed("2. Main topic")
    }

    @Test
    fun `show notes render under a header and the link count is in the actions`() {
        seedEpisode(
            descriptionHtml = "<p>Show notes body</p><a href=\"https://good.example/page\">good</a>",
        )
        showScreen()

        // SectionHeader uppercases its title.
        composeRule.pressDownUntilRowDisplayed(str(R.string.episode_show_notes).uppercase())
        composeRule.pressDownUntilRowDisplayed("Show notes body")
        composeRule.pressDownUntilRowDisplayed("7 " + str(R.string.episode_action_links, 1))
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
        composeRule.waitUntilExactlyOneExists(hasText("First note line"), timeoutMillis = 5_000)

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

        composeRule.onNodeWithText("OK").assertDoesNotExist()
        composeRule.onNodeWithText(str(R.string.hint_player)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.hint_play_pause)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.hint_player)).performClick()

        assertEquals(Screen.NowPlaying, navigator.current)
    }

    private fun pressDown() {
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
    }

    private fun assertExactlyOneSelected(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(isSelected(), useUnmergedTree = true)
                .fetchSemanticsNodes().size == 1 &&
                composeRule.onAllNodes(
                    isSelected() and hasAnyDescendant(hasText(text, substring = true)),
                    useUnmergedTree = true,
                ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodes(isSelected(), useUnmergedTree = true).assertCountEquals(1)
        composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText(text, substring = true)),
            useUnmergedTree = true,
        ).assertIsSelected()
    }

    private fun assertFocusRingAndFill(text: String) {
        val bounds = composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText(text, substring = true)),
            useUnmergedTree = true,
        ).getUnclippedBoundsInRoot()
        val density = composeRule.density
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val y = with(density) { ((bounds.top + bounds.bottom) / 2).toPx() }.toInt()
            .coerceIn(0, pixels.height - 1)
        val left = with(density) { bounds.left.toPx() }.toInt().coerceIn(0, pixels.width - 1)
        // The semantics bounds may sit either side of the row's 8dp inset, so
        // scan past the inset and 2dp primary stroke instead of assuming an edge.
        val right = with(density) { (bounds.left + 12.dp).toPx() }.toInt()
            .coerceIn(left, pixels.width - 1)
        val scheme = podcastsColorScheme(darkTheme = false)
        val primary = scheme.primary.toArgb()
        val borderX = (left..right).firstOrNull { x -> pixels[x, y].toArgb() == primary }
        assertTrue("$text has no primary focus ring", borderX != null)
        val fillX = (borderX!! + with(density) { 2.dp.toPx() }.toInt() + 2)
            .coerceAtMost(pixels.width - 1)
        assertEquals(
            "$text should sit on the focused container fill",
            scheme.surfaceContainerHigh.toArgb(),
            pixels[fillX, y].toArgb(),
        )
    }

    private companion object {
        const val EPISODE_ID = "episode-screen-episode"
        const val EPISODE_TITLE = "Episode screen episode"
        const val LONG_EPISODE_TITLE = "PAVE Studios shows head to Disney+ and Hulu"
    }
}
