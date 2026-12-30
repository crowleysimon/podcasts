package com.crowleysimon.podcasts

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.testing.PlaybackServiceRule
import com.crowleysimon.podcasts.testing.robots.PodcastsAppRobot
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class QueueFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val app = PodcastsAppRobot()

    @get:Rule(order = 2)
    val playbackRule = PlaybackServiceRule()

    private val composeRule get() = app.composeRule

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var queue: QueueRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Before
    fun setUp() {
        hiltRule.inject()
        // Queue actions now connect on demand. Give Robolectric the same explicit
        // service binder used by the other real-controller tests, rather than
        // racing its implicit bind/stop handling between a click and looper idle.
        playbackRule.registerService()
        runBlocking {
            database.clearAllTables()
            val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
            listOf("e1", "e2", "e3").forEach { id ->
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
                            durationSeconds = null,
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
            listOf("e1", "e2", "e3").forEach { queue.enqueue(it) }
        }
    }

    @Test
    fun queueJumpKeepsTheRestOfTheQueue() {
        app.moreMenu.openQueue()

        composeRule.waitUntilExactlyOneExists(hasText("Episode e2"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Episode e2").assertIsDisplayed()

        composeRule.onNodeWithText("Episode e2").performClick()
        app.await {
            // Room read of the queue order after the row click; the click does not pump.
            app.waitForIdle()
            runBlocking { queue.queueEntries().map { it.episodeId } } == listOf("e2", "e1", "e3")
        }
        runBlocking { assertEquals(listOf("e2", "e1", "e3"), queue.queueEntries().map { it.episodeId }) }
    }

    @Test
    fun queueClearAsksForConfirmation() {
        app.moreMenu.openQueue()
        app.queue.requestClearQueue()
        runBlocking { assertEquals(3, queue.queueEntries().size) }

        app.queue.confirmClear()

        app.await {
            // Room read of the emptied queue after "Clear"; the dialog click does not pump.
            app.waitForIdle()
            runBlocking { queue.queueEntries().isEmpty() }
        }
        app.queue.awaitEmpty()
    }
}
