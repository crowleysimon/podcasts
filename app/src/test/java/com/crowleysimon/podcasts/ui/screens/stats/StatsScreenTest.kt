package com.crowleysimon.podcasts.ui.screens.stats

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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

@RunWith(RobolectricTestRunner::class)
class StatsScreenTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val composeRule = createComposeRule()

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
        composeRule.setContent {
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

        composeRule.waitUntilExactlyOneExists(hasText("Time listened"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("1 h").assertIsDisplayed()
        composeRule.onNodeWithText("13 min").assertIsDisplayed()
        composeRule.onNodeWithText("18 min").assertIsDisplayed()
        composeRule.onNodeWithText("1").assertIsDisplayed()
    }

    @Test
    fun `the empty state explains how to start`() {
        show()

        composeRule.waitUntilExactlyOneExists(
            hasText("No listening yet — play an episode and your stats will show up here"),
            timeoutMillis = 5_000,
        )
    }

    @Test
    fun `the hint bar is hidden in the empty state`() {
        show()

        composeRule.waitUntilExactlyOneExists(
            hasText("No listening yet — play an episode and your stats will show up here"),
            timeoutMillis = 5_000,
        )

        composeRule.onNodeWithTag("hint-bar").assertDoesNotExist()
    }
}
