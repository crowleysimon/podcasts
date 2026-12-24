package com.crowleysimon.podcasts.ui.screens.nowplaying

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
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
 * NowPlayingMoreScreen had no render test — NowPlayingMoreTest covers the inner
 * NowPlayingMoreContent composable only. This wires the real ViewModel in, so
 * the episode that comes off the playback connection is what gets rendered.
 */
@RunWith(RobolectricTestRunner::class)
class NowPlayingMoreScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var settings: SettingsStore
    private var podcastId: String = ""
    private val openedPodcasts = mutableListOf<String>()

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class NoopDownloadScheduler : DownloadScheduler {
        override fun enqueue(episodeId: String, expedited: Boolean) = Unit
        override fun cancel(episodeId: String) = Unit
    }

    private class FixedConnection(
        context: Context,
        scope: CoroutineScope,
        episodeId: String?,
    ) : PlaybackConnection(context, scope) {
        override val state: StateFlow<PlayerState> =
            MutableStateFlow(PlayerState(currentEpisodeId = episodeId))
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

    private fun seedEpisode(played: Boolean = false, link: String? = "https://example.com/e1") {
        runBlocking {
            val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
            this@NowPlayingMoreScreenTest.podcastId = podcastId
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = EPISODE_ID,
                        podcastId = podcastId,
                        guid = EPISODE_ID,
                        title = EPISODE_TITLE,
                        descriptionHtml = null,
                        link = link,
                        audioUrl = "https://example.com/e1.mp3",
                        audioLengthBytes = null,
                        audioMimeType = null,
                        durationSeconds = 600,
                        publishedAt = 1_000,
                        imageUrl = null,
                        seasonNumber = null,
                        episodeNumber = null,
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
        }
    }

    private fun showScreen(playingEpisodeId: String? = EPISODE_ID) {
        val connection = FixedConnection(context, scope, playingEpisodeId)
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
            NowPlayingMoreScreen(
                onClose = { closed++ },
                onOpenPodcast = { openedPodcasts += it },
                viewModel = viewModel,
            )
        }
    }

    private fun str(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    @Test
    fun `the header names the options screen and the playing episode`() {
        seedEpisode()
        showScreen()

        composeRule.waitUntilExactlyOneExists(
            hasText(EPISODE_TITLE, substring = true),
            timeoutMillis = 5_000,
        )
        composeRule.onNodeWithText(str(R.string.title_episode_options)).assertIsDisplayed()
        // ScreenHeader renders the subtitle with a two-space separator.
        composeRule.onNodeWithText("  $EPISODE_TITLE").assertIsDisplayed()
    }

    @Test
    fun `the episode actions are numbered with go to podcast last`() {
        seedEpisode()
        showScreen()

        composeRule.waitUntilExactlyOneExists(
            hasText("1 " + str(R.string.episode_action_mark_played)),
            timeoutMillis = 5_000,
        )
        composeRule.onNodeWithText("2 " + str(R.string.action_share_episode)).assertIsDisplayed()
        composeRule.onNodeWithText("3 " + str(R.string.action_open_episode_page)).assertIsDisplayed()
        composeRule.onNodeWithText("4 " + str(R.string.action_go_to_podcast)).assertIsDisplayed()
    }

    @Test
    fun `go to podcast passes the episode's podcast`() {
        seedEpisode()
        showScreen()
        composeRule.waitUntilExactlyOneExists(
            hasText("4 " + str(R.string.action_go_to_podcast)),
            timeoutMillis = 5_000,
        )

        composeRule.onNodeWithText("4 " + str(R.string.action_go_to_podcast)).performClick()

        assertEquals(listOf(podcastId), openedPodcasts)
    }

    @Test
    fun `an episode with no link drops the page row`() {
        seedEpisode(link = null)
        showScreen()

        composeRule.waitUntilExactlyOneExists(
            hasText("1 " + str(R.string.episode_action_mark_played)),
            timeoutMillis = 5_000,
        )
        composeRule.onNodeWithText(
            str(R.string.action_open_episode_page),
            substring = true,
        ).assertDoesNotExist()
    }

    @Test
    fun `mark played actually flips the episode`() {
        seedEpisode()
        showScreen()
        composeRule.waitUntilExactlyOneExists(
            hasText("1 " + str(R.string.episode_action_mark_played)),
            timeoutMillis = 5_000,
        )

        composeRule.onNodeWithText("1 " + str(R.string.episode_action_mark_played)).performClick()

        composeRule.waitUntilExactlyOneExists(
            hasText("1 " + str(R.string.episode_action_mark_unplayed)),
            timeoutMillis = 5_000,
        )
        runBlocking { assertEquals(true, episodes.getEpisode(EPISODE_ID)!!.played) }
    }

    @Test
    fun `the hint bar is hidden on episode options`() {
        seedEpisode()
        showScreen()
        composeRule.waitUntilExactlyOneExists(
            hasText("1 " + str(R.string.episode_action_mark_played)),
            timeoutMillis = 5_000,
        )

        composeRule.onNodeWithTag("hint-bar").assertDoesNotExist()
        composeRule.onNodeWithText(str(R.string.hint_close)).assertDoesNotExist()
    }

    @Test
    fun `with nothing playing the screen renders nothing`() {
        seedEpisode()
        showScreen(playingEpisodeId = null)

        composeRule.onNodeWithText(str(R.string.title_episode_options)).assertDoesNotExist()
    }

    private companion object {
        const val EPISODE_ID = "now-playing-more-episode"
        const val EPISODE_TITLE = "Now playing more episode"
    }
}
