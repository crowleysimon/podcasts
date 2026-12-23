package com.crowleysimon.podcasts.playback

import android.content.Context
import android.os.Bundle
import androidx.media3.common.C
import androidx.media3.session.MediaController
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.RecordingLog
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.RETURNS_DEEP_STUBS
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackCoordinatorTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var episodes: EpisodeRepository
    private lateinit var queue: QueueRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class RecordingConnection(
        context: Context,
        scope: CoroutineScope,
        initial: PlayerState = PlayerState.Empty,
    ) : PlaybackConnection(context, scope) {

        private val fake = MutableStateFlow(initial)
        override val state: StateFlow<PlayerState> = fake
        var controllerMediaItemId: String? = null
        val commands = mutableListOf<Pair<String, Bundle>>()

        override suspend fun <T> withController(block: suspend (MediaController) -> T): T? =
            block(mock(MediaController::class.java, RETURNS_DEEP_STUBS))

        override suspend fun currentMediaItemId(): String? = controllerMediaItemId

        var chapterSeek: Pair<String, Long>? = null
        internal override suspend fun seekToCurrentItem(positionMs: Long): Boolean {
            chapterSeek = checkNotNull(controllerMediaItemId) to positionMs
            return true
        }

        override suspend fun sendCustomCommand(action: String, args: Bundle): Boolean {
            commands += action to args
            return true
        }
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        episodes = EpisodeRepository(database.podcastDao(), clock)
        queue = QueueRepository(database.podcastDao(), clock)
    }

    @After
    fun tearDown() {
        scope.cancel()
        database.close()
    }

    private suspend fun seedEpisode(id: String, audioUrl: String) {
        val podcasts = PodcastRepository(database.podcastDao(), clock)
        val podcastId = podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = id,
                    podcastId = podcastId,
                    guid = id,
                    title = id,
                    descriptionHtml = null,
                    link = null,
                    audioUrl = audioUrl,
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

    private fun coordinator(
        connection: PlaybackConnection,
        log: DiagnosticLog = DiagnosticLog.NoOp,
    ): PlaybackCoordinator {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return PlaybackCoordinator(
            connection = connection,
            queue = queue,
            episodes = episodes,
            settings = testSettingsStore(context, scope),
            log = log,
        )
    }

    @Test
    fun `playEpisode queues the episode and starts it through the service`() = runTest {
        seedEpisode("e1", "https://example.com/e1.mp3")
        val connection = RecordingConnection(
            ApplicationProvider.getApplicationContext(),
            scope,
        )

        coordinator(connection).playEpisode("e1")

        assertEquals("e1", queue.queueEntries().first().episodeId)
        val (action, args) = connection.commands.single()
        assertEquals(PlaybackService.ACTION_PLAY_EPISODE, action)
        assertEquals("e1", args.getString(PlaybackService.KEY_PLAY_EPISODE_ID))
    }

    @Test
    fun `playEpisode logs the start and a command that the service did not receive`() = runTest {
        seedEpisode("e1", "https://example.com/e1.mp3")
        val log = RecordingLog()
        val connection = object : PlaybackConnection(
            ApplicationProvider.getApplicationContext(),
            scope,
        ) {
            override val state: StateFlow<PlayerState> = MutableStateFlow(PlayerState.Empty)
            override suspend fun sendCustomCommand(action: String, args: Bundle): Boolean = false
        }

        coordinator(connection, log).playEpisode("e1")

        val text = log.read()
        assertTrue("start not logged:\n$text", text.contains("Starting episode e1"))
        assertTrue("undelivered command not logged:\n$text", text.contains("not delivered"))
    }

    @Test
    fun `playEpisode logs when an episode is not playable`() = runTest {
        seedEpisode("e2", "http://example.com/e2.mp3")
        val log = RecordingLog()
        val connection = RecordingConnection(
            ApplicationProvider.getApplicationContext(),
            scope,
        )

        coordinator(connection, log).playEpisode("e2")

        val text = log.read()
        assertTrue("unplayable episode not logged:\n$text", text.contains("e2"))
        assertTrue("reason not logged:\n$text", text.contains("not playable"))
    }

    @Test
    fun `jumpTo keeps the other queue items`() = runTest {
        seedEpisode("e1", "https://example.com/e1.mp3")
        seedEpisode("e2", "https://example.com/e2.mp3")
        seedEpisode("e3", "https://example.com/e3.mp3")
        queue.enqueue("e1")
        queue.enqueue("e2")
        queue.enqueue("e3")
        val connection = RecordingConnection(
            ApplicationProvider.getApplicationContext(),
            scope,
        )

        coordinator(connection).jumpTo("e3")

        assertEquals(listOf("e3", "e1", "e2"), queue.queueEntries().map { it.episodeId })
    }

    @Test
    fun `playEpisode ignores episodes that are not https`() = runTest {
        seedEpisode("e2", "http://example.com/e2.mp3")
        val connection = RecordingConnection(
            ApplicationProvider.getApplicationContext(),
            scope,
        )

        coordinator(connection).playEpisode("e2")

        assertTrue(queue.queueEntries().isEmpty())
        assertTrue(connection.commands.isEmpty())
    }

    @Test
    fun `seekToChapter switches to a non-current episode and carries the chapter position`() = runTest {
        seedEpisode("e1", "https://example.com/e1.mp3")
        seedEpisode("e2", "https://example.com/e2.mp3")
        queue.playNow("e1")
        val connection = RecordingConnection(
            ApplicationProvider.getApplicationContext(),
            scope,
            PlayerState(currentEpisodeId = "e1"),
        )

        coordinator(connection).seekToChapter("e2", 300_000)

        assertEquals(listOf("e2", "e1"), queue.queueEntries().map { it.episodeId })
        val (action, args) = connection.commands.single()
        assertEquals(PlaybackService.ACTION_PLAY_EPISODE, action)
        assertEquals("e2", args.getString(PlaybackService.KEY_PLAY_EPISODE_ID))
        assertEquals(300_000L, args.getLong(PlaybackService.KEY_START_POSITION_MS))
    }

    @Test
    fun `seekToChapter seeks in place when the controller already plays the episode despite a stale state`() = runTest {
        seedEpisode("e1", "https://example.com/e1.mp3")
        seedEpisode("e2", "https://example.com/e2.mp3")
        queue.playNow("e1")
        val connection = RecordingConnection(
            ApplicationProvider.getApplicationContext(),
            scope,
            PlayerState(currentEpisodeId = "e2"),
        )
        connection.controllerMediaItemId = "e1"

        coordinator(connection).seekToChapter("e1", 300_000)

        assertTrue(connection.commands.isEmpty())
        assertEquals("e1" to 300_000L, connection.chapterSeek)
        assertEquals(listOf("e1"), queue.queueEntries().map { it.episodeId })
    }

    @Test
    fun `seekToChapter ignores episodes that are not https`() = runTest {
        seedEpisode("e3", "http://example.com/e3.mp3")
        val connection = RecordingConnection(
            ApplicationProvider.getApplicationContext(),
            scope,
            PlayerState(currentEpisodeId = "e1"),
        )

        coordinator(connection).seekToChapter("e3", 300_000)

        assertTrue(queue.queueEntries().isEmpty())
        assertTrue(connection.commands.isEmpty())
    }

    @Test
    fun `seek target with unknown duration moves relative to the current position`() {
        assertEquals(90_000, seekTarget(positionMs = 60_000, durationMs = C.TIME_UNSET, deltaMs = 30_000))
        assertEquals(30_000, seekTarget(positionMs = 60_000, durationMs = C.TIME_UNSET, deltaMs = -30_000))
    }

    @Test
    fun `seek target with a known duration clamps to the episode bounds`() {
        assertEquals(600_000, seekTarget(positionMs = 590_000, durationMs = 600_000, deltaMs = 30_000))
        assertEquals(0, seekTarget(positionMs = 10_000, durationMs = 600_000, deltaMs = -30_000))
        assertEquals(45_000, seekTarget(positionMs = 15_000, durationMs = 600_000, deltaMs = 30_000))
    }
}
