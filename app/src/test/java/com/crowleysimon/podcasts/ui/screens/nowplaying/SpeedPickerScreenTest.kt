package com.crowleysimon.podcasts.ui.screens.nowplaying

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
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
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
import com.crowleysimon.podcasts.testing.pressDownUntilRowDisplayed
import com.crowleysimon.podcasts.testing.testSettingsStore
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
 * SpeedPickerScreen had no render test — SpeedOptionsTest covers the option
 * builder only. The preset labels, the current-speed subtitle and the reset row
 * are all things a user reads on this screen.
 */
@RunWith(RobolectricTestRunner::class)
class SpeedPickerScreenTest {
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

    private class FixedConnection(
        context: Context,
        scope: CoroutineScope,
        speed: Float,
    ) : PlaybackConnection(context, scope) {
        override val state: StateFlow<PlayerState> =
            MutableStateFlow(PlayerState(currentEpisodeId = "e1", speed = speed))
    }

    private val viewModels = mutableListOf<NowPlayingViewModel>()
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
        runBlocking { seedEpisode() }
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

    private fun seedEpisode(speedOverride: Float? = null) {
        runBlocking {
            val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = "e1",
                        podcastId = podcastId,
                        guid = "e1",
                        title = "Speed episode",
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
                        speedOverride = speedOverride,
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

    private fun showScreen(speed: Float = 1.0f) {
        val connection = FixedConnection(context, scope, speed)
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
        ).also { viewModels += it }
        composeRule.setContent {
            SpeedPickerScreen(onClose = { closed++ }, viewModel = viewModel)
        }
        composeRule.onNodeWithText(str(R.string.title_playback_speed)).assertIsDisplayed()
    }

    private fun str(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    @Test
    fun `every preset is listed and the header names the current speed`() {
        // 1.0 is near the top of the list; the picker opens scrolled to the current
        // speed, so starting at 1.0 keeps the first presets in view.
        showScreen(speed = 1.0f)

        listOf("0.9×", "0.95×", "1.0×", "1.05×", "1.1×", "1.15×", "1.2×", "1.25×", "1.5×", "1.75×", "2.0×")
            .forEach { label -> composeRule.pressDownUntilRowDisplayed(label) }
        composeRule.onNodeWithText(str(R.string.speed_current, "1.0"), substring = true)
            .assertIsDisplayed()
    }

    @Test
    fun `no reset row without an episode override`() {
        showScreen(speed = 1.5f)

        composeRule.onNodeWithText(str(R.string.speed_reset_default)).assertDoesNotExist()
    }

    @Test
    fun `an episode override adds the reset row`() {
        seedEpisode(speedOverride = 1.5f)
        showScreen(speed = 1.0f)

        composeRule.pressDownUntilRowDisplayed(str(R.string.speed_reset_default))
    }

    @Test
    fun `choosing a speed closes the picker`() {
        showScreen()

        composeRule.pressDownUntilRowDisplayed("1.5×")
        composeRule.onNodeWithText("1.5×").performClick()

        assertEquals(1, closed)
    }

    @Test
    fun `the hint bar is hidden on the speed picker`() {
        showScreen()

        composeRule.onNodeWithTag("hint-bar").assertDoesNotExist()
        composeRule.onNodeWithText(str(R.string.hint_close)).assertDoesNotExist()
    }
}
