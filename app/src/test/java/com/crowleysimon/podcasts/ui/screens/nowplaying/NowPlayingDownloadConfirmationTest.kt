package com.crowleysimon.podcasts.ui.screens.nowplaying

import android.content.Context
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.testSettingsStore
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.theme.PodcastsTheme
import com.crowleysimon.podcasts.ui.theme.podcastsAccents
import com.crowleysimon.podcasts.ui.theme.podcastsColorScheme
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Deleting a download from Now Playing must go through the same confirmation
 * as the episode screen rather than deleting on a single OK, and its label
 * must not read as the positive success accent.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NowPlayingDownloadConfirmationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var downloads: DownloadRepository
    private lateinit var settings: SettingsStore
    private lateinit var navigator: Navigator
    private lateinit var controller: AppController
    private lateinit var downloadFile: File

    private val clock = Clock.fixed(Instant.parse("2026-09-14T10:00:00Z"), ZoneId.of("UTC"))

    private class NoopDownloadScheduler : DownloadScheduler {
        override fun enqueue(episodeId: String, expedited: Boolean) = Unit
        override fun cancel(episodeId: String) = Unit
    }

    private class FakeConnection(
        context: Context,
        scope: CoroutineScope,
    ) : PlaybackConnection(context, scope) {
        override val state: StateFlow<PlayerState> = MutableStateFlow(
            PlayerState(
                currentEpisodeId = EPISODE_ID,
                isPlaying = false,
                durationMs = 600_000,
                positionMs = 0,
            ),
        )
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
        downloads = DownloadRepository(database.podcastDao(), clock, context)
        settings = testSettingsStore(context, scope)
        navigator = Navigator()
        controller = AppController(navigator)
        runBlocking { seedDownloadedEpisode() }
    }

    @After
    fun tearDown() {
        scope.cancel()
        database.close()
    }

    private suspend fun seedDownloadedEpisode() {
        val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = EPISODE_ID,
                    podcastId = podcastId,
                    guid = EPISODE_ID,
                    title = EPISODE_TITLE,
                    descriptionHtml = null,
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
        downloadFile = File(context.filesDir, "downloads/$podcastId/$EPISODE_ID.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(64))
        }
        downloads.markDownloaded(EPISODE_ID, downloadFile.absolutePath, downloadFile.length())
    }

    private fun showScreen() {
        val connection = FakeConnection(context, scope)
        val viewModel = NowPlayingViewModel(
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
            settings = settings,
        )
        composeRule.setContent {
            PodcastsTheme(darkTheme = false) {
                NowPlayingScreen(navigator = navigator, controller = controller, viewModel = viewModel)
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText(EPISODE_TITLE)).fetchSemanticsNodes().size == 1
        }
    }

    private fun focusDownloadRow() {
        repeat(5) {
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        }
        composeRule.onNodeWithText(DELETE_LABEL).assertIsDisplayed()
    }

    private fun storedState(): String? = runBlocking {
        downloads.getEpisode(EPISODE_ID)?.downloadState
    }

    private fun openConfirmation() {
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntilExactlyOneExists(hasText(DIALOG_MESSAGE), timeoutMillis = 5_000)
    }

    @Test
    fun theDownloadRowConfirmsBeforeDeletingAndUsesADestructiveColour() {
        showScreen()
        focusDownloadRow()

        assertDownloadLabelIsDestructive()

        // OK only opens the confirmation; the download and its file stay put.
        openConfirmation()
        assertEquals(
            "opening the confirmation must keep the download",
            DownloadState.DOWNLOADED.name,
            storedState(),
        )
        assertTrue("opening the confirmation must keep the file", downloadFile.exists())

        composeRule.onNodeWithTag("confirm-cancel").performClick()
        composeRule.waitUntilDoesNotExist(hasText(DIALOG_MESSAGE), timeoutMillis = 5_000)
        assertEquals("Cancel must keep the download state", DownloadState.DOWNLOADED.name, storedState())
        assertTrue("Cancel must keep the downloaded file", downloadFile.exists())

        // Only the dialog's Delete action resets the download and removes the file.
        composeRule.onNodeWithText(DELETE_LABEL).performClick()
        composeRule.waitUntilExactlyOneExists(hasText(DIALOG_MESSAGE), timeoutMillis = 5_000)
        composeRule.onNodeWithTag("confirm-action").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking { downloads.getEpisode(EPISODE_ID)?.downloadState == DownloadState.NONE.name }
        }
        assertEquals(
            "confirming Delete must reset the state",
            DownloadState.NONE.name,
            storedState(),
        )
        assertFalse("confirming Delete must delete the file", downloadFile.exists())
    }

    private fun assertDownloadLabelIsDestructive() {
        val bounds = composeRule.onNodeWithText(DELETE_LABEL).getUnclippedBoundsInRoot()
        val density = composeRule.density
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val left = with(density) { bounds.left.toPx() }.toInt().coerceIn(0, pixels.width - 1)
        val right = with(density) { bounds.right.toPx() }.toInt().coerceIn(left, pixels.width - 1)
        val top = with(density) { bounds.top.toPx() }.toInt().coerceIn(0, pixels.height - 1)
        val bottom = with(density) { bounds.bottom.toPx() }.toInt().coerceIn(top, pixels.height - 1)
        val error = podcastsColorScheme(darkTheme = false).error.toArgb()
        val success = podcastsAccents(darkTheme = false).success.toArgb()
        var errorPixels = 0
        var successPixels = 0
        for (y in top..bottom) {
            for (x in left..right) {
                when (pixels[x, y].toArgb()) {
                    error -> errorPixels++
                    success -> successPixels++
                }
            }
        }
        assertTrue("the Delete download label is not painted in the error colour", errorPixels > 0)
        assertEquals("the Delete download label must not use the success colour", 0, successPixels)
    }

    private companion object {
        const val EPISODE_ID = "now-playing-download-confirmation"
        const val EPISODE_TITLE = "Now playing download confirmation"
        const val DELETE_LABEL = "Download: delete"
        const val DIALOG_MESSAGE = "Delete the downloaded audio file? It can be downloaded again."
    }
}
