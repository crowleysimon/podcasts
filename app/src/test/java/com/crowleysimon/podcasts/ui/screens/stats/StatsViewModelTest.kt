package com.crowleysimon.podcasts.ui.screens.stats

import androidx.lifecycle.viewModelScope
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.ListeningSessionEntity
import com.crowleysimon.podcasts.data.ListeningStatsRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StatsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var database: PodcastsDatabase
    private lateinit var repository: ListeningStatsRepository
    private val clock = Clock.fixed(Instant.parse("2026-09-19T10:00:00Z"), ZoneId.of("UTC"))

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        repository = ListeningStatsRepository(database.listeningSessionDao())
    }

    private val viewModels = mutableListOf<StatsViewModel>()

    @After
    fun tearDown() {
        runBlocking {
            viewModels.forEach { vm ->
                vm.viewModelScope.cancel()
                vm.viewModelScope.coroutineContext[Job]?.join()
            }
        }
        database.close()
    }

    private fun viewModel() = StatsViewModel(repository, clock).also { viewModels += it }

    private suspend fun record(
        id: String,
        wallMs: Long,
        contentMs: Long = wallMs,
        silenceMs: Long = 0,
        introSkippedMs: Long = 0,
        outroSkippedMs: Long = 0,
        episodeId: String = "e1",
        completed: Boolean = false,
    ) {
        repository.record(
            ListeningSessionEntity(
                id = id, episodeId = episodeId, podcastId = "p1", podcastTitle = "Show",
                startedAt = 1_000, endedAt = 2_000, wallMs = wallMs, contentMs = contentMs,
                silenceMs = silenceMs, speed = 1f, seekForwardMs = 0, seekBackMs = 0,
                introSkippedMs = introSkippedMs, outroSkippedMs = outroSkippedMs,
                completed = completed,
            ),
        )
    }

    @Test
    fun `totals render as formatted strings with a tracking date`() = runTest {
        record(id = "s1", wallMs = 3_600_000, contentMs = 4_680_000)
        record(
            id = "s2", wallMs = 60_000, silenceMs = 300_000,
            introSkippedMs = 60_000, outroSkippedMs = 120_000, completed = true,
        )

        val state = viewModel().state.first { it.hasData }

        assertTrue(state.hasData)
        assertEquals("1 h 1 m", state.listened)
        assertEquals("18 min", state.speedSaved)
        assertEquals("5 min", state.silenceSaved)
        assertEquals("3 min", state.skipSaved)
        assertEquals("26 min", state.saved)
        assertEquals(1, state.episodesFinished)
        assertEquals("1 Jan 1970", state.trackingSince)
    }

    @Test
    fun `an empty repository reports no data`() = runTest {
        val state = viewModel().state.first()

        assertFalse(state.hasData)
        assertEquals(0, state.episodesFinished)
    }
}
