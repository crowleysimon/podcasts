package com.crowleysimon.podcasts.ui.screens.nowplaying

import android.content.Context
import com.crowleysimon.podcasts.testing.robots.RobotKey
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
import com.crowleysimon.podcasts.testing.robots.NowPlayingDownloadConfirmationRobot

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
    val robot = NowPlayingDownloadConfirmationRobot()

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
        robot.setContent {
            PodcastsTheme(darkTheme = false) {
                NowPlayingScreen(navigator = navigator, controller = controller, viewModel = viewModel)
            }
        }
        robot.waitUntil(timeoutMillis = 5_000) {
            robot.textCount(EPISODE_TITLE) == 1
        }
    }

    private fun focusDownloadRow() {
        repeat(5) {
            robot.pressDirectionDown()
        }
        robot.assertTextDisplayed(DELETE_LABEL)
    }

    private fun storedState(): String? = runBlocking {
        downloads.getEpisode(EPISODE_ID)?.downloadState
    }

    private fun openConfirmation() {
        robot.pressDirectionCenter()
        robot.awaitExactText(DIALOG_MESSAGE, timeoutMillis = 5_000)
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

        robot.clickTag("confirm-cancel")
        robot.awaitAbsentText(DIALOG_MESSAGE, timeoutMillis = 5_000)
        assertEquals("Cancel must keep the download state", DownloadState.DOWNLOADED.name, storedState())
        assertTrue("Cancel must keep the downloaded file", downloadFile.exists())

        // Only the dialog's Delete action resets the download and removes the file.
        robot.clickText(DELETE_LABEL)
        robot.awaitExactText(DIALOG_MESSAGE, timeoutMillis = 5_000)
        robot.clickTag("confirm-action")
        robot.waitUntil(timeoutMillis = 5_000) {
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
        robot.assertDownloadLabelIsDestructive()
    }

    private companion object {
        const val EPISODE_ID = "now-playing-download-confirmation"
        const val EPISODE_TITLE = "Now playing download confirmation"
        const val DELETE_LABEL = "Download: delete"
        const val DIALOG_MESSAGE = "Delete the downloaded audio file? It can be downloaded again."
    }
}
