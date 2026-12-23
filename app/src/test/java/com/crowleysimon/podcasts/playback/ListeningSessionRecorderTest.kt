package com.crowleysimon.podcasts.playback

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.ListeningSessionEntity
import com.crowleysimon.podcasts.data.ListeningStatsRepository
import com.crowleysimon.podcasts.data.ListeningTotals
import com.crowleysimon.podcasts.data.ListeningSessionDao
import com.crowleysimon.podcasts.data.PodcastsDatabase
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ListeningSessionRecorderTest {
    private class MutableClock(private var now: Instant, private val zone: ZoneId) : Clock() {
        override fun getZone(): ZoneId = zone
        override fun withZone(zone: ZoneId): Clock = MutableClock(now, zone)
        override fun instant(): Instant = now
        fun advance(ms: Long) {
            now = now.plusMillis(ms)
        }
    }

    private lateinit var database: PodcastsDatabase
    private lateinit var stats: ListeningStatsRepository
    private val clock = MutableClock(Instant.parse("2026-09-19T10:00:00Z"), ZoneId.of("UTC"))
    private var snapshotValue: RecorderSnapshot? = null
    private var recordedId = 0

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        stats = ListeningStatsRepository(database.listeningSessionDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun recorder() = ListeningSessionRecorder(
        stats = stats,
        clock = clock,
        identity = { SessionIdentity("p1", "Show") },
        snapshot = { snapshotValue },
        idFactory = { "session-${recordedId++}" },
    )

    private fun playing(
        episodeId: String = "e1",
        positionMs: Long = 0,
        durationMs: Long = 600_000,
        speed: Float = 1f,
    ) {
        snapshotValue = RecorderSnapshot(episodeId, positionMs, durationMs, speed, isPlaying = true)
    }

    private suspend fun sessions(): List<ListeningSessionEntity> =
        database.listeningSessionDao().sessions()

    @Test
    fun `wall and content accumulate while playing`() = runTest {
        val recorder = recorder()
        playing(positionMs = 0)
        recorder.onTick()
        clock.advance(1_000)
        playing(positionMs = 1_000)
        recorder.onTick()
        clock.advance(1_000)
        playing(positionMs = 2_000)
        recorder.onTick()
        recorder.stop()

        val session = sessions().single()
        assertEquals(2_000L, session.wallMs)
        assertEquals(2_000L, session.contentMs)
        assertEquals(0L, session.silenceMs)
    }

    @Test
    fun `silence is only counted while the setting is on`() = runTest {
        val recorder = recorder()
        recorder.setSkipSilence(true)
        playing(positionMs = 0)
        recorder.onTick()
        clock.advance(1_000)
        playing(positionMs = 1_500)
        recorder.onTick()
        recorder.stop()

        val session = sessions().single()
        assertEquals(1_000L, session.wallMs)
        assertEquals(1_500L, session.contentMs)
        assertEquals(500L, session.silenceMs)
    }

    @Test
    fun `silence is ignored when the setting is off`() = runTest {
        val recorder = recorder()
        playing(positionMs = 0)
        recorder.onTick()
        clock.advance(1_000)
        playing(positionMs = 1_500)
        recorder.onTick()
        recorder.stop()

        assertEquals(0L, sessions().single().silenceMs)
    }

    @Test
    fun `seeks are recorded and excluded from content`() = runTest {
        val recorder = recorder()
        playing(positionMs = 0)
        recorder.onTick()
        clock.advance(1_000)
        playing(positionMs = 1_000)
        recorder.onTick()

        recorder.noteSeek(30_000)
        clock.advance(1_000)
        playing(positionMs = 31_000)
        recorder.onTick()
        recorder.noteSeek(-5_000)
        clock.advance(1_000)
        playing(positionMs = 26_000)
        recorder.onTick()
        recorder.stop()

        val session = sessions().single()
        assertEquals(3_000L, session.wallMs)
        assertEquals(1_000L, session.contentMs)
        assertEquals(30_000L, session.seekForwardMs)
        assertEquals(5_000L, session.seekBackMs)
    }

    @Test
    fun `pause closes the session and resume opens a new one`() = runTest {
        val recorder = recorder()
        playing(positionMs = 0)
        recorder.onTick()
        clock.advance(1_000)
        playing(positionMs = 1_000)
        recorder.onTick()

        snapshotValue = RecorderSnapshot("e1", 1_000, 600_000, 1f, isPlaying = false)
        clock.advance(1_000)
        recorder.onTick()
        clock.advance(1_000)
        playing(positionMs = 2_000)
        recorder.onTick()
        clock.advance(1_000)
        playing(positionMs = 3_000)
        recorder.onTick()
        recorder.stop()

        val sessions = sessions()
        assertEquals(2, sessions.size)
        assertEquals(1_000L, sessions[0].wallMs)
        assertEquals(1_000L, sessions[1].wallMs)
    }

    @Test
    fun `episode change splits sessions`() = runTest {
        val recorder = recorder()
        playing(episodeId = "e1", positionMs = 0)
        recorder.onTick()
        clock.advance(1_000)
        playing(episodeId = "e1", positionMs = 1_000)
        recorder.onTick()

        clock.advance(1_000)
        playing(episodeId = "e2", positionMs = 0)
        recorder.onTick()
        clock.advance(1_000)
        playing(episodeId = "e2", positionMs = 1_000)
        recorder.onTick()
        recorder.stop()

        val sessions = sessions()
        assertEquals(listOf("e1", "e2"), sessions.map { it.episodeId })
    }

    @Test
    fun `speed change splits sessions`() = runTest {
        val recorder = recorder()
        playing(positionMs = 0, speed = 1f)
        recorder.onTick()
        clock.advance(1_000)
        playing(positionMs = 1_000, speed = 1f)
        recorder.onTick()

        clock.advance(1_000)
        playing(positionMs = 2_500, speed = 1.5f)
        recorder.onTick()
        clock.advance(1_000)
        playing(positionMs = 4_000, speed = 1.5f)
        recorder.onTick()
        recorder.stop()

        val sessions = sessions()
        assertEquals(listOf(1f, 1.5f), sessions.map { it.speed })
    }

    @Test
    fun `intro and outro skips are attributed to the session`() = runTest {
        val recorder = recorder()
        recorder.noteIntroSkip("e1", 30_000)
        playing(positionMs = 30_000)
        recorder.onTick()
        clock.advance(1_000)
        playing(positionMs = 31_000)
        recorder.onTick()
        recorder.noteOutroSkip("e1", 45_000)
        recorder.stop()

        val session = sessions().single()
        assertEquals(30_000L, session.introSkippedMs)
        assertEquals(45_000L, session.outroSkippedMs)
    }

    @Test
    fun cancelledCloseRetainsTheSessionForFinalFlush() = runTest {
        val insertStarted = CompletableDeferred<Unit>()
        var attempts = 0
        val recorded = mutableListOf<ListeningSessionEntity>()
        val dao = object : ListeningSessionDao {
            override suspend fun insert(session: ListeningSessionEntity) {
                attempts++
                if (attempts == 1) {
                    insertStarted.complete(Unit)
                    awaitCancellation()
                }
                recorded += session
            }

            override suspend fun sessions() = recorded.toList()
            override fun observeTotals(): Flow<ListeningTotals> = emptyFlow()
        }
        val recorder = ListeningSessionRecorder(
            stats = ListeningStatsRepository(dao),
            clock = clock,
            identity = { SessionIdentity("p1", "Show") },
            snapshot = { snapshotValue },
        )
        playing()
        recorder.onTick()
        clock.advance(1_000)
        playing(positionMs = 1_000)
        recorder.onTick()

        val cancelledClose = launch { recorder.stop() }
        insertStarted.await()
        cancelledClose.cancelAndJoin()
        recorder.stop()

        assertEquals(2, attempts)
        assertEquals(1_000L, recorded.single().wallMs)
    }

    @Test
    fun `completed is set when the session ends near the end`() = runTest {
        val recorder = recorder()
        playing(positionMs = 590_000, durationMs = 600_000)
        recorder.onTick()
        clock.advance(1_000)
        playing(positionMs = 591_000, durationMs = 600_000)
        recorder.onTick()
        recorder.stop()

        assertTrue(sessions().single().completed)
    }

    @Test
    fun `sessions with no audible time are dropped`() = runTest {
        val recorder = recorder()
        playing(positionMs = 0)
        recorder.onTick()
        recorder.stop()

        assertEquals(emptyList<ListeningSessionEntity>(), sessions())
    }
}
