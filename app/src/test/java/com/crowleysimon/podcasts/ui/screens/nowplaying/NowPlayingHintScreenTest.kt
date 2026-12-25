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
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.Screen
import com.crowleysimon.podcasts.testing.testSettingsStore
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
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.NowPlayingHintScreenRobot

@RunWith(RobolectricTestRunner::class)
class NowPlayingHintScreenTest {
    @get:Rule
    val robot = NowPlayingHintScreenRobot()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var settings: SettingsStore
    private lateinit var navigator: Navigator
    private lateinit var controller: AppController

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
                isPlaying = true,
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
        settings = testSettingsStore(context, scope)
        navigator = Navigator()
        controller = AppController(navigator)
        runBlocking { seedShow() }
    }

    @After
    fun tearDown() {
        scope.cancel()
        database.close()
    }

    private suspend fun seedShow() {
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
    }

    private fun showScreen() {
        val connection = FakeConnection(context, scope)
        val downloads = DownloadRepository(database.podcastDao(), clock, context)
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
            NowPlayingScreen(navigator = navigator, controller = controller, viewModel = viewModel)
        }
        robot.waitUntil(timeoutMillis = 5_000) {
            robot.textCount(EPISODE_TITLE) == 1
        }
    }

    @Test
    fun `the horizontal hint follows the focused row`() {
        showScreen()

        robot.assertTextAbsent("OK")
        robot.assertTextDisplayed("◀▶")
        robot.assertTextDisplayed("Seek")
        robot.assertTextAbsent("Adjust")
        assertEquals(1, robot.textCount("Play/Pause"))

        robot.pressDirectionDown()

        robot.assertTextDisplayed("◀▶")
        robot.assertTextDisplayed("Adjust")
        robot.assertTextAbsent("Seek")

        // Wrap up from Transport to Download, which has no horizontal action.
        robot.pressDirectionUp()
        robot.pressDirectionUp()

        robot.assertTextAbsent("◀▶")
        robot.assertTextAbsent("Seek")
        robot.assertTextAbsent("Adjust")
        robot.assertTextDisplayed("Play/Pause")
    }

    @Test
    fun `tapping the Adjust hint steps the focused speed row`() {
        showScreen()

        robot.pressDirectionDown()
        robot.clickText("Adjust")

        robot.waitUntil(timeoutMillis = 5_000) {
            runBlocking { episodes.getEpisode(EPISODE_ID)?.speedOverride != null }
        }
        assertEquals(1.05f, runBlocking { episodes.getEpisode(EPISODE_ID)?.speedOverride })
    }

    @Test
    fun `the header shows the show name once`() {
        showScreen()

        val showNameNodes = robot.anyTextNodeCount("Show", "  Show")
        assertEquals(1, showNameNodes)
        robot.assertTextDisplayed("Now Playing")
    }

    @Test
    fun `the pound hint closes the player`() {
        showScreen()

        robot.assertTextDisplayed("Close")
        robot.assertTextAbsent("Player")
    }

    private companion object {
        const val EPISODE_ID = "now-playing-hint-episode"
        const val EPISODE_TITLE = "Now playing hint episode"
    }
}
