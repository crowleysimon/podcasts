package com.crowleysimon.podcasts.ui.screens.queue

import androidx.lifecycle.viewModelScope
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import com.crowleysimon.podcasts.testing.testSettingsStore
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
class QueueViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var queue: QueueRepository
    private lateinit var settings: SettingsStore

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
        queue = QueueRepository(database.podcastDao(), clock)
        settings = testSettingsStore(context, scope)
    }

    private val viewModels = mutableListOf<QueueViewModel>()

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

    private class FakeConnection(context: Context, scope: CoroutineScope, episodeId: String?) :
        PlaybackConnection(context, scope) {
        override val state: StateFlow<PlayerState> =
            MutableStateFlow(PlayerState(currentEpisodeId = episodeId))
    }

    private fun viewModel(
        connection: PlaybackConnection = PlaybackConnection(
            ApplicationProvider.getApplicationContext(),
            scope,
        ),
    ): QueueViewModel {
        return QueueViewModel(
            queue = queue,
            episodes = episodes,
            coordinator = PlaybackCoordinator(connection, queue, episodes, settings),
            connection = connection,
        ).also { viewModels += it }
    }

    private suspend fun seedEpisodes() {
        val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
        listOf("e1", "e2", "e3").forEach { id ->
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = id,
                        podcastId = podcastId,
                        guid = id,
                        title = id,
                        descriptionHtml = null,
                        link = null,
                        audioUrl = "https://example.com/$id.mp3",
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
    }

    @Test
    fun `reorder and remove rewrite the queue`() = runTest {
        seedEpisodes()
        listOf("e1", "e2", "e3").forEach { queue.enqueue(it) }
        val vm = viewModel()

        vm.moveDown("e1")
        assertEquals(listOf("e2", "e1", "e3"), queue.queueEntries().map { it.episodeId })

        vm.moveUp("e3")
        assertEquals(listOf("e2", "e3", "e1"), queue.queueEntries().map { it.episodeId })

        vm.remove("e2")
        assertEquals(listOf("e3", "e1"), queue.queueEntries().map { it.episodeId })
    }

    @Test
    fun `clear empties the queue`() = runTest {
        seedEpisodes()
        listOf("e1", "e2").forEach { queue.enqueue(it) }
        val vm = viewModel()

        vm.clear()

        assertEquals(0, queue.queueEntries().size)
        assertEquals(0, vm.entries.first().size)
    }

    @Test
    fun `mark all played and clear marks episodes played`() = runTest {
        seedEpisodes()
        listOf("e1", "e2").forEach { queue.enqueue(it) }
        val vm = viewModel()

        vm.markAllPlayedAndClear()

        assertEquals(0, queue.queueEntries().size)
        assertEquals(true, episodes.getEpisode("e1")!!.played)
        assertEquals(true, episodes.getEpisode("e2")!!.played)
    }

    @Test
    fun `current is null when the playing episode is not in the queue`() = runTest {
        seedEpisodes()
        listOf("e1", "e2").forEach { queue.enqueue(it) }
        val vm = viewModel(FakeConnection(ApplicationProvider.getApplicationContext(), scope, "e9"))

        assertNull(vm.current.first())
    }

    @Test
    fun `current matches the playing episode when it is in the queue`() = runTest {
        seedEpisodes()
        listOf("e1", "e2").forEach { queue.enqueue(it) }
        val vm = viewModel(FakeConnection(ApplicationProvider.getApplicationContext(), scope, "e2"))

        assertEquals("e2", vm.current.first()?.episodeId)
    }
}
