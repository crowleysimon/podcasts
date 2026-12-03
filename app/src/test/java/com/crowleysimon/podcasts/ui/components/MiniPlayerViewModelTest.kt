package com.crowleysimon.podcasts.ui.components

import androidx.lifecycle.viewModelScope
import android.content.Context
import androidx.media3.session.MediaController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MiniPlayerViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class FakeConnection(
        context: Context,
        scope: CoroutineScope,
        initial: PlayerState,
    ) : PlaybackConnection(context, scope) {
        private val fake = MutableStateFlow(initial)
        override val state: StateFlow<PlayerState> = fake
        override suspend fun <T> withController(block: suspend (MediaController) -> T): T? = null
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
    }

    private val viewModels = mutableListOf<MiniPlayerViewModel>()

    @After
    fun tearDown() {
        runBlocking {
            viewModels.forEach { vm ->
                vm.viewModelScope.cancel()
                vm.viewModelScope.coroutineContext[Job]?.join()
            }
        }
        scope.cancel()
        database.close()
    }

    private fun viewModel(connection: PlaybackConnection): MiniPlayerViewModel =
        MiniPlayerViewModel(
            episodes = episodes,
            podcasts = podcasts,
            connection = connection,
        ).also { viewModels += it }

    private fun connection(initial: PlayerState = PlayerState.Empty): PlaybackConnection =
        FakeConnection(ApplicationProvider.getApplicationContext(), scope, initial)

    private suspend fun seedEpisode(id: String, podcastImageUrl: String? = null) {
        val podcastId = podcasts.addPodcast(
            "Show",
            "https://example.com/feed",
            null,
            null,
            null,
            podcastImageUrl,
        )
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = id,
                    podcastId = podcastId,
                    guid = id,
                    title = "Episode $id",
                    descriptionHtml = null,
                    link = null,
                    audioUrl = "https://example.com/$id.mp3",
                    audioLengthBytes = null,
                    audioMimeType = null,
                    durationSeconds = 1_800,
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

    @Test
    fun `info is null when nothing is playing`() = runTest {
        seedEpisode("e1")

        assertNull(viewModel(connection()).info.first())
    }

    @Test
    fun `info exposes the current episode and its podcast title`() = runTest {
        seedEpisode("e1")

        val info = viewModel(connection(PlayerState(currentEpisodeId = "e1")))
            .info
            .first { it != null }

        assertEquals("e1", info?.episode?.id)
        assertEquals("Show", info?.podcastTitle)
    }

    @Test
    fun `info carries the podcast artwork when the episode has none`() = runTest {
        seedEpisode("e1", podcastImageUrl = "https://example.com/show.jpg")

        val info = viewModel(connection(PlayerState(currentEpisodeId = "e1")))
            .info
            .first { it != null }

        assertEquals("https://example.com/show.jpg", info?.podcastImageUrl)
    }
}
