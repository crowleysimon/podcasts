package com.crowleysimon.podcasts.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ListeningStatsRepositoryTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var repository: ListeningStatsRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        repository = ListeningStatsRepository(database.listeningSessionDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun session(
        id: String = "s1",
        episodeId: String = "e1",
        startedAt: Long = 1_000,
        wallMs: Long = 0,
        contentMs: Long = 0,
        silenceMs: Long = 0,
        introSkippedMs: Long = 0,
        outroSkippedMs: Long = 0,
        completed: Boolean = false,
    ) = ListeningSessionEntity(
        id = id,
        episodeId = episodeId,
        podcastId = "p1",
        podcastTitle = "Show",
        startedAt = startedAt,
        endedAt = startedAt + wallMs,
        wallMs = wallMs,
        contentMs = contentMs,
        silenceMs = silenceMs,
        speed = 1f,
        seekForwardMs = 0,
        seekBackMs = 0,
        introSkippedMs = introSkippedMs,
        outroSkippedMs = outroSkippedMs,
        completed = completed,
    )

    @Test
    fun `totals sum sessions and compute savings`() = runTest {
        repository.record(session(id = "s1", wallMs = 1_000, contentMs = 1_300))
        repository.record(session(id = "s2", wallMs = 2_000, silenceMs = 500, introSkippedMs = 100, outroSkippedMs = 200))

        val totals = repository.observeTotals().first()
        assertEquals(3_000L, totals.listenedMs)
        assertEquals(300L, totals.speedSavedMs)
        assertEquals(500L, totals.silenceSavedMs)
        assertEquals(300L, totals.skipSavedMs)
    }

    @Test
    fun `slow listening cannot produce negative speed savings`() = runTest {
        repository.record(session(id = "s1", wallMs = 1_000, contentMs = 800))

        assertEquals(0L, repository.observeTotals().first().speedSavedMs)
    }

    @Test
    fun `finished episodes counts distinct completed episodes`() = runTest {
        repository.record(session(id = "s1", episodeId = "e1", completed = true))
        repository.record(session(id = "s2", episodeId = "e1", completed = true))
        repository.record(session(id = "s3", episodeId = "e2", completed = true))
        repository.record(session(id = "s4", episodeId = "e3", completed = false))

        assertEquals(2, repository.observeTotals().first().finishedEpisodes)
    }

    @Test
    fun `tracking since is the earliest session and empty totals are zero`() = runTest {
        repository.record(session(id = "s1", startedAt = 5_000))
        repository.record(session(id = "s2", startedAt = 2_000))

        assertEquals(2_000L, repository.observeTotals().first().trackingSince)
    }

    @Test
    fun `an empty table yields zeroes and no tracking date`() = runTest {
        val totals = repository.observeTotals().first()
        assertEquals(0L, totals.listenedMs)
        assertEquals(0L, totals.speedSavedMs)
        assertEquals(0L, totals.silenceSavedMs)
        assertEquals(0L, totals.skipSavedMs)
        assertEquals(0, totals.finishedEpisodes)
        assertNull(totals.trackingSince)
    }
}
