package com.crowleysimon.podcasts.ui.screens.nowplaying

import android.content.Context
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Now Playing header at the narrow end of the supported range. At 200dp
 * the 16dp row padding, the fixed 96dp artwork and the 12dp column gap left
 * the two-line title only ~60dp, about five characters per line, so both
 * title lines ellipsised to noise while the transport row below stayed
 * readable. Below ~240dp the header now drops the artwork to 64dp and the
 * weighted title column takes the remaining width; at 385dp the geometry is
 * unchanged (96dp artwork), matching what 0006 already had.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w200dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NowPlayingNarrowWidthTest {
    @get:Rule
    val composeRule = createComposeRule()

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
        val podcastId = podcasts.addPodcast(
            "Podnews Daily - podcast industry and podcasting",
            "https://example.com/feed",
            null,
            null,
            null,
            null,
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
        composeRule.setContent {
            NowPlayingScreen(navigator = navigator, controller = controller, viewModel = viewModel)
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText(EPISODE_TITLE)).fetchSemanticsNodes().size == 1
        }
    }

    @Test
    fun `the header artwork shrinks to 64dp at 200dp`() {
        showScreen()

        val artwork = composeRule
            .onNodeWithTag("now-playing-artwork", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        assertTrue("artwork was ${artwork.width} wide at 200dp", artwork.width <= 64.dp)
        assertTrue("artwork was ${artwork.height} tall at 200dp", artwork.height <= 64.dp)
    }

    @Test
    fun `the two-line title keeps at least 88dp at 200dp`() {
        showScreen()

        val title = composeRule
            .onNodeWithText(EPISODE_TITLE)
            .getUnclippedBoundsInRoot()

        // 200 - 2*16 row padding - 64 artwork - 12 column gap = 92dp. The
        // fixed 96dp artwork this replaces left the title only ~60dp, about
        // five characters per line, and fails the floor.
        assertTrue("title was ${title.width} wide at 200dp", title.width >= 88.dp)
    }

    @Test
    @Config(qualifiers = "w385dp-h800dp")
    fun `a 385dp header keeps the 96dp artwork`() {
        showScreen()

        val artwork = composeRule
            .onNodeWithTag("now-playing-artwork", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()

        assertEquals(96f, artwork.width.value, 1f)
        assertEquals(96f, artwork.height.value, 1f)
    }

    private companion object {
        const val EPISODE_ID = "now-playing-narrow-episode"
        const val EPISODE_TITLE = "Apple Podcasts algorithm drops country-specific curation"
    }
}
