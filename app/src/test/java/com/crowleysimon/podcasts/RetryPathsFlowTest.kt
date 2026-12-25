package com.crowleysimon.podcasts

import android.view.KeyEvent
import com.crowleysimon.podcasts.testing.robots.RobotKey
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.network.PodcastSearchClient
import com.crowleysimon.podcasts.network.PodcastSearchResult
import com.crowleysimon.podcasts.testing.FakeDownloadScheduler
import com.crowleysimon.podcasts.testing.FakePodcastSearchClient
import com.crowleysimon.podcasts.testing.dispatchKey
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.crowleysimon.podcasts.testing.robots.RetryPathsFlowRobot

/**
 * The retry paths: Search's "Apple Podcasts unavailable — OK to retry" row
 * (X-4) and Downloads' failed-row / Retry all enqueues (DL-2).
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class RetryPathsFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val robot = RetryPathsFlowRobot()

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var searchClient: PodcastSearchClient

    @Inject
    lateinit var downloadScheduler: DownloadScheduler

    private val fakeSearch get() = searchClient as FakePodcastSearchClient

    private val fakeScheduler get() = downloadScheduler as FakeDownloadScheduler

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            database.clearAllTables()
            val podcastId = podcasts.addPodcast(
                SHOW_TITLE,
                "https://example.com/feed",
                null,
                null,
                null,
                null,
            )
            database.podcastDao().upsertEpisodes(
                listOf(
                    failedEpisode("failed-one", podcastId, "HTTP 404"),
                    failedEpisode("failed-two", podcastId, "HTTP 500"),
                ),
            )
        }
    }

    private fun failedEpisode(id: String, podcastId: String, error: String) = EpisodeEntity(
        id = id,
        podcastId = podcastId,
        guid = id,
        title = "Failed episode $id",
        descriptionHtml = null,
        link = null,
        audioUrl = "https://example.com/$id.mp3",
        audioLengthBytes = null,
        audioMimeType = "audio/mpeg",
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
        downloadState = DownloadState.FAILED.name,
        downloadPath = null,
        downloadedBytes = 0,
        downloadTotalBytes = null,
        downloadError = error,
        firstSeenAt = 1_000,
        updatedAt = 1_000,
    )

    private fun press(keyCode: Int) {
        robot.runOnActivity { dispatchKey(keyCode) }
        robot.waitForIdle()
    }

    private fun openMoreRow(number: Int, label: String) {
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_STAR)
        robot.awaitExactText("$number $label", substring = true, timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_0 + number)
        robot.waitForIdle()
    }

    private fun runSearch(query: String) {
        openMoreRow(9, "Search")
        robot.awaitExactTextInput(timeoutMillis = 5_000)
        robot.typeIntoTextField(query)
        robot.pressDirectionCenter()
    }

    // -------------------------------------------------------------------- X-4

    @Test
    fun searchFailureShowsTheRetryRowAndRetryRerunsTheQuery() {
        fakeSearch.error = IOException("catalogue down")
        runSearch("any")
        robot.awaitExactText("Apple Podcasts unavailable — OK to retry", timeoutMillis = 10_000,)
        assertEquals(1, fakeSearch.calls)

        // Recover and use the Retry row itself.
        fakeSearch.error = null
        fakeSearch.results = listOf(
            PodcastSearchResult(
                collectionId = 1,
                title = "Recovered Show",
                author = null,
                feedUrl = "https://recovered.example/feed",
                artworkUrl = null,
                trackCount = 1,
                genre = null,
                country = null,
            ),
        )
        robot.pressDirectionDown()
        robot.pressDirectionCenter()

        robot.awaitExactText("Recovered Show", timeoutMillis = 10_000)
        assertEquals("the Retry row must rerun the query", 2, fakeSearch.calls)
    }

    // ------------------------------------------------------------------- DL-2

    @Test
    fun failedRowRetryEnqueuesThatEpisode() {
        openMoreRow(4, "Downloads")
        robot.awaitExactText("Failed episode failed-one", timeoutMillis = 5_000)

        // Selection starts on Retry all; one Down reaches the first failed row.
        robot.pressDirectionDown()
        robot.pressDirectionCenter()

        robot.waitUntil(timeoutMillis = 5_000) {
            robot.waitForIdle()
            fakeScheduler.enqueued.contains("failed-one")
        }
        assertEquals(
            DownloadState.QUEUED.name,
            runBlocking { database.podcastDao().getEpisode("failed-one")?.downloadState },
        )
    }

    @Test
    fun retryAllEnqueuesEveryFailedEpisodeAndShowsTheStatusLine() {
        openMoreRow(4, "Downloads")
        robot.awaitExactText("Failed episode failed-one", timeoutMillis = 5_000)
        robot.awaitExactText("Retry all", timeoutMillis = 5_000)

        // Selection starts on Retry all (first selectable row).
        robot.pressDirectionCenter()

        robot.waitUntil(timeoutMillis = 5_000) {
            robot.waitForIdle()
            fakeScheduler.enqueued.containsAll(listOf("failed-one", "failed-two"))
        }
        robot.awaitExactText("Retrying 2 downloads", timeoutMillis = 5_000)
        assertBothQueued()
    }

    private fun assertBothQueued() {
        robot.waitUntil(timeoutMillis = 5_000) {
            robot.waitForIdle()
            runBlocking {
                database.podcastDao().getEpisode("failed-one")?.downloadState == DownloadState.QUEUED.name &&
                    database.podcastDao().getEpisode("failed-two")?.downloadState == DownloadState.QUEUED.name
            }
        }
    }

    private companion object {
        const val SHOW_TITLE = "Retry Show"
    }
}
