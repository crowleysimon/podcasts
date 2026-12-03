package com.crowleysimon.podcasts.ui.screens.nowplaying

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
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
import com.crowleysimon.podcasts.data.ParsedChapter
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.playback.SleepTimerPreset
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
 * SleepPickerScreen had no render test — SleepOptionsTest covers the option
 * builder only. What a user sees is the preset labels, the tick on the running
 * one, and the subtitle naming the current timer.
 */
@RunWith(RobolectricTestRunner::class)
class SleepPickerScreenTest {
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

    private class FixedConnection(
        context: Context,
        scope: CoroutineScope,
        state: PlayerState,
    ) : PlaybackConnection(context, scope) {
        override val state: StateFlow<PlayerState> = MutableStateFlow(state)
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
        chapters = ChapterRepository(database.podcastDao(), clock)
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

    private fun seedEpisode(withChapters: Boolean) {
        runBlocking {
            val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = EPISODE_ID,
                        podcastId = podcastId,
                        guid = EPISODE_ID,
                        title = "Sleep episode",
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
            if (withChapters) {
                chapters.replace(
                    EPISODE_ID,
                    listOf(ParsedChapter(0, "Cold open", null), ParsedChapter(65_000, "Main topic", null)),
                    "PODCASTING_2_0",
                )
            }
        }
    }

    private fun showScreen(
        preset: SleepTimerPreset = SleepTimerPreset.OFF,
        remainingMs: Long? = null,
        withChapters: Boolean = false,
    ) {
        val connection = FixedConnection(
            context,
            scope,
            PlayerState(
                currentEpisodeId = EPISODE_ID,
                sleepTimerPreset = preset,
                sleepTimerRemainingMs = remainingMs,
            ),
        )
        val downloads = DownloadRepository(database.podcastDao(), clock, context)
        val viewModel = NowPlayingViewModel(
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
            settings = settings,
        ).also { viewModels += it }
        composeRule.setContent {
            SleepPickerScreen(onClose = { closed++ }, viewModel = viewModel)
        }
        composeRule.onNodeWithText(str(R.string.title_sleep_timer)).assertIsDisplayed()
    }

    private fun str(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    @Test
    fun `the minute presets plus end of episode and off are offered`() {
        seedEpisode(withChapters = false)
        // The timer is off, so every preset but "Off" reads plain and "Off" is
        // the ticked one.
        showScreen()

        listOf("5 min", "10 min", "15 min", "30 min", "45 min", "60 min", "End of episode")
            .forEach { label -> composeRule.pressDownUntilRowDisplayed(label) }
        composeRule.pressDownUntilRowDisplayed("Off")
        composeRule.onNode(hasText("Off") and hasContentDescription(str(R.string.cd_selected)))
            .assertIsDisplayed()
        // Chapter presets need chapters to be meaningful.
        composeRule.onNodeWithText("In 1 chapter").assertDoesNotExist()
    }

    @Test
    fun `chapter presets appear once the episode has chapters`() {
        seedEpisode(withChapters = true)
        showScreen()

        listOf("In 1 chapter", "In 3 chapters", "In 5 chapters")
            .forEach { label -> composeRule.pressDownUntilRowDisplayed(label) }
    }

    @Test
    fun `the running preset is ticked and named in the subtitle`() {
        seedEpisode(withChapters = false)
        showScreen(preset = SleepTimerPreset.THIRTY, remainingMs = 120_000)

        composeRule.onNodeWithText(str(R.string.sleep_current, "30 min"), substring = true)
            .assertIsDisplayed()
        composeRule.pressDownUntilRowDisplayed("30 min")
        composeRule.onNode(hasText("30 min") and hasContentDescription(str(R.string.cd_selected)))
            .assertIsDisplayed()
    }

    @Test
    fun `extend rows appear while a countdown runs`() {
        seedEpisode(withChapters = false)
        showScreen(preset = SleepTimerPreset.THIRTY, remainingMs = 60_000)

        composeRule.pressDownUntilRowDisplayed(str(R.string.sleep_extend_one))
        composeRule.pressDownUntilRowDisplayed(str(R.string.sleep_extend_five))
    }

    @Test
    fun `choosing a preset closes the picker`() {
        seedEpisode(withChapters = false)
        showScreen()

        composeRule.onNodeWithText("15 min").performClick()

        assertEquals(1, closed)
    }

    @Test
    fun `the hint bar is hidden on the sleep picker`() {
        seedEpisode(withChapters = false)
        showScreen()

        composeRule.onNodeWithTag("hint-bar").assertDoesNotExist()
        composeRule.onNodeWithText(str(R.string.hint_close)).assertDoesNotExist()
    }

    private companion object {
        const val EPISODE_ID = "sleep-picker-episode"
    }
}
