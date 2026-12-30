package com.crowleysimon.podcasts.ui

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.ViewModel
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
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.FakeRefresher
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
import com.crowleysimon.podcasts.testing.installFakeImageLoader
import com.crowleysimon.podcasts.testing.testSettingsStore
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.screens.episode.EpisodeScreen
import com.crowleysimon.podcasts.ui.screens.episode.EpisodeViewModel
import com.crowleysimon.podcasts.ui.screens.queue.QueueScreen
import com.crowleysimon.podcasts.ui.screens.queue.QueueViewModel
import com.crowleysimon.podcasts.ui.screens.show.ShowMoreScreen
import com.crowleysimon.podcasts.ui.screens.show.ShowViewModel
import com.crowleysimon.podcasts.ui.theme.PodcastsTheme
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog

/**
 * Destructive ConfirmDialogs own focus while open, so the focused row behind them on
 * Episode, Show options and Queue must drop its selection ring until Back dismisses the
 * modal. The non-v2 rule is required here: under v2 the dialog window never takes focus,
 * so its focused button cannot be observed.
 */
@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
class ConfirmDialogRowFocusTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))
    private val refresher = FakeRefresher()
    private val viewModels = mutableListOf<ViewModel>()

    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var chapters: ChapterRepository
    private lateinit var queue: QueueRepository
    private lateinit var downloads: DownloadRepository
    private lateinit var settings: SettingsStore
    private lateinit var navigator: Navigator
    private lateinit var controller: AppController

    private class NoopDownloadScheduler : DownloadScheduler {
        override fun enqueue(episodeId: String, expedited: Boolean) = Unit
        override fun cancel(episodeId: String) = Unit
    }

    private class FixedConnection(
        context: Context,
        scope: CoroutineScope,
        state: PlayerState = PlayerState(),
    ) : PlaybackConnection(context, scope) {
        override val state: StateFlow<PlayerState> = MutableStateFlow(state)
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
        chapters = ChapterRepository(database.podcastDao(), clock)
        queue = QueueRepository(database.podcastDao(), clock)
        downloads = DownloadRepository(database.podcastDao(), clock, context)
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

    private fun str(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    private fun seedShowAndEpisode(
        downloadState: DownloadState = DownloadState.NONE,
        enqueue: Boolean = false,
    ): String = runBlocking {
        val podcastId = podcasts.addPodcast(
            title = SHOW_TITLE,
            feedUrl = "https://example.com/feed",
            siteUrl = "https://example.com",
            descriptionHtml = null,
            author = null,
            imageUrl = null,
        )
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = EPISODE_ID,
                    podcastId = podcastId,
                    guid = EPISODE_ID,
                    title = EPISODE_TITLE,
                    descriptionHtml = null,
                    link = null,
                    audioUrl = "https://example.com/e1.mp3",
                    audioLengthBytes = null,
                    audioMimeType = null,
                    durationSeconds = 600,
                    publishedAt = clock.millis() - 2 * 60 * 60 * 1000,
                    imageUrl = null,
                    seasonNumber = null,
                    episodeNumber = null,
                    chaptersUrl = null,
                    played = false,
                    playedAt = null,
                    playbackPositionMs = 0,
                    lastPlayedAt = null,
                    speedOverride = null,
                    downloadState = downloadState.name,
                    downloadPath = if (downloadState == DownloadState.DOWNLOADED) "/tmp/e1.mp3" else null,
                    downloadedBytes = 0,
                    downloadTotalBytes = null,
                    downloadError = null,
                    firstSeenAt = 1_000,
                    updatedAt = 1_000,
                ),
            ),
        )
        if (enqueue) {
            queue.enqueue(EPISODE_ID)
        }
        podcastId
    }

    private fun dismissDialogViaBack(dialogLabel: String, message: String) {
        composeRule.runOnUiThread {
            requireNotNull(ShadowDialog.getLatestDialog()) { "$dialogLabel dialog not found" }
                .onBackPressed()
        }
        composeRule.waitUntilDoesNotExist(hasText(message), timeoutMillis = 5_000)
    }

    private fun assertDialogOwnsFocus(message: String) {
        composeRule.onNodeWithText(message).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.common_cancel)).assertIsFocused()
        composeRule.onAllNodes(isSelected(), useUnmergedTree = true).assertCountEquals(0)
    }

    private fun showShowMoreScreen(podcastId: String) {
        val connection = FixedConnection(context, scope)
        val viewModel = ShowViewModel(
            podcasts = podcasts,
            episodes = episodes,
            refresher = refresher,
            coordinator = PlaybackCoordinator(connection, queue, episodes, settings),
            enqueuer = DownloadEnqueuer(downloads, NoopDownloadScheduler()),
            storage = StorageManager(downloads, context),
            clock = clock,
        ).also { viewModels += it }
        composeRule.setContent {
            ShowMoreScreen(
                podcastId = podcastId,
                onClose = {},
                onUnsubscribed = {},
                viewModel = viewModel,
            )
        }
        composeRule.waitUntilExactlyOneExists(
            hasText(SHOW_TITLE, substring = true),
            timeoutMillis = 5_000,
        )
    }

    @Test
    fun `episode delete download dialog suppresses the row ring and restores it on Back`() {
        seedShowAndEpisode(downloadState = DownloadState.DOWNLOADED)
        val connection = FixedConnection(context, scope)
        val viewModel = EpisodeViewModel(
            episodes = episodes,
            podcasts = podcasts,
            chapters = chapters,
            queue = queue,
            downloads = downloads,
            enqueuer = DownloadEnqueuer(downloads, NoopDownloadScheduler()),
            coordinator = PlaybackCoordinator(connection, queue, episodes, settings),
            connection = connection,
            storage = StorageManager(downloads, context),
            settings = settings,
            clock = clock,
        ).also { viewModels += it }
        composeRule.setContent {
            PodcastsTheme(darkTheme = false) {
                EpisodeScreen(
                    episodeId = EPISODE_ID,
                    navigator = navigator,
                    controller = controller,
                    viewModel = viewModel,
                )
            }
        }
        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)

        repeat(2) { composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) } }
        val deleteRow = composeRule.onNodeWithText("3 " + str(R.string.episode_download_delete))
        deleteRow.assertIsSelected()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        val message = str(R.string.episode_download_delete_message)
        assertDialogOwnsFocus(message)

        dismissDialogViaBack("Delete download", message)
        deleteRow.assertIsSelected()
    }

    @Test
    fun `show options mark all played dialog suppresses the row ring and restores it on Back`() {
        showShowMoreScreen(seedShowAndEpisode())

        repeat(5) { composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) } }
        val markAllRow = composeRule.onNodeWithText("6 " + str(R.string.show_more_mark_all_played))
        markAllRow.assertIsSelected()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        val message = str(R.string.show_more_mark_all_played_message, SHOW_TITLE)
        assertDialogOwnsFocus(message)

        dismissDialogViaBack("Mark all played", message)
        markAllRow.assertIsSelected()
    }

    @Test
    fun `show options unsubscribe dialog suppresses the row ring and restores it on Back`() {
        showShowMoreScreen(seedShowAndEpisode())

        repeat(6) { composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) } }
        val unsubscribeRow = composeRule.onNodeWithText("7 " + str(R.string.action_unsubscribe))
        unsubscribeRow.assertIsSelected()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        val message = str(R.string.show_more_unsubscribe_message, SHOW_TITLE)
        assertDialogOwnsFocus(message)

        dismissDialogViaBack("Unsubscribe", message)
        unsubscribeRow.assertIsSelected()
    }

    @Test
    fun `queue clear dialog suppresses the row ring and restores it on Back`() {
        seedShowAndEpisode(enqueue = true)
        val connection = FixedConnection(context, scope)
        val viewModel = QueueViewModel(
            queue = queue,
            episodes = episodes,
            coordinator = PlaybackCoordinator(connection, queue, episodes, settings),
            connection = connection,
        ).also { viewModels += it }
        composeRule.setContent {
            QueueScreen(navigator = navigator, controller = controller, viewModel = viewModel)
        }
        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        val clearRow = composeRule.onNodeWithText(str(R.string.queue_clear))
        clearRow.assertIsSelected()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        val message = str(R.string.queue_clear_message)
        assertDialogOwnsFocus(message)

        dismissDialogViaBack("Clear queue", message)
        clearRow.assertIsSelected()
    }

    companion object {
        private const val SHOW_TITLE = "Deep Dive Show"
        private const val EPISODE_ID = "e1"
        private const val EPISODE_TITLE = "First episode"
    }
}
