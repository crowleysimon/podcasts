package com.crowleysimon.podcasts.ui.screens.stats

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.ListeningSessionEntity
import com.crowleysimon.podcasts.data.ListeningStatsRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.StatsScreenRobot

@RunWith(RobolectricTestRunner::class)
class StatsScreenTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val robot = StatsScreenRobot()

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

    @After
    fun tearDown() {
        database.close()
    }

    private fun show() {
        val viewModel = StatsViewModel(repository, clock)
        robot.setContent {
            MaterialTheme {
                StatsScreen(onClose = {}, viewModel = viewModel)
            }
        }
    }

    @Test
    fun `totals are rendered`() {
        runBlocking {
            repository.record(
                ListeningSessionEntity(
                    id = "s1", episodeId = "e1", podcastId = "p1", podcastTitle = "Show",
                    startedAt = 1_000, endedAt = 2_000, wallMs = 3_600_000, contentMs = 4_680_000,
                    silenceMs = 300_000, speed = 1f, seekForwardMs = 0, seekBackMs = 0,
                    introSkippedMs = 0, outroSkippedMs = 0, completed = true,
                ),
            )
        }
        show()

        robot.awaitExactText("Time listened", timeoutMillis = 5_000)
        robot.assertTextDisplayed("1 h")
        robot.assertTextDisplayed("13 min")
        robot.assertTextDisplayed("18 min")
        robot.assertTextDisplayed("1")
    }

    @Test
    fun `the empty state explains how to start`() {
        show()

        robot.awaitExactText("No listening yet — play an episode and your stats will show up here", timeoutMillis = 5_000,)
    }

    @Test
    fun `the hint bar is hidden in the empty state`() {
        show()

        robot.awaitExactText("No listening yet — play an episode and your stats will show up here", timeoutMillis = 5_000,)

        robot.assertTagAbsent("hint-bar")
    }
}
