package com.crowleysimon.podcasts

import android.view.KeyEvent
import androidx.compose.ui.test.hasText
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.network.PodcastSearchClient
import com.crowleysimon.podcasts.network.PodcastSearchResult
import com.crowleysimon.podcasts.testing.FakeDownloadScheduler
import com.crowleysimon.podcasts.testing.FakePodcastSearchClient
import com.crowleysimon.podcasts.testing.robots.PodcastsAppRobot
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
    val app = PodcastsAppRobot()

    private val composeRule get() = app.composeRule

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

    private fun openMoreRow(number: Int, label: String) {
        app.home.awaitLoaded()
        app.openMore()
        composeRule.waitUntilExactlyOneExists(hasText("$number $label", substring = true), timeoutMillis = 5_000)
        app.pressKey(KeyEvent.KEYCODE_0 + number)
        app.waitForIdle()
    }

    private fun runSearch(query: String) {
        openMoreRow(9, "Search")
        app.search.awaitShown()
        app.search.typeQuery(query)
        app.dpadCenter()
    }

    // -------------------------------------------------------------------- X-4

    @Test
    fun searchFailureShowsTheRetryRowAndRetryRerunsTheQuery() {
        fakeSearch.error = IOException("catalogue down")
        runSearch("any")
        composeRule.waitUntilExactlyOneExists(
            hasText("Apple Podcasts unavailable — OK to retry"),
            timeoutMillis = 10_000,
        )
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
        app.dpadDown()
        app.dpadCenter()

        composeRule.waitUntilExactlyOneExists(hasText("Recovered Show"), timeoutMillis = 10_000)
        assertEquals("the Retry row must rerun the query", 2, fakeSearch.calls)
    }

    // ------------------------------------------------------------------- DL-2

    @Test
    fun failedRowRetryEnqueuesThatEpisode() {
        openMoreRow(4, "Downloads")
        composeRule.waitUntilExactlyOneExists(hasText("Failed episode failed-one"), timeoutMillis = 5_000)

        // Selection starts on Retry all; one Down reaches the first failed row.
        app.dpadDown()
        app.dpadCenter()

        app.await {
            app.waitForIdle()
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
        composeRule.waitUntilExactlyOneExists(hasText("Failed episode failed-one"), timeoutMillis = 5_000)
        composeRule.waitUntilExactlyOneExists(hasText("Retry all"), timeoutMillis = 5_000)

        // Selection starts on Retry all (first selectable row).
        app.dpadCenter()

        app.await {
            app.waitForIdle()
            fakeScheduler.enqueued.containsAll(listOf("failed-one", "failed-two"))
        }
        composeRule.waitUntilExactlyOneExists(hasText("Retrying 2 downloads"), timeoutMillis = 5_000)
        assertBothQueued()
    }

    private fun assertBothQueued() {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.waitForIdle()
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
