package com.crowleysimon.podcasts

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.testing.dispatchKey
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class DownloadsFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var downloads: DownloadRepository

    @Inject
    lateinit var database: PodcastsDatabase

    private lateinit var podcastId: String

    @Before
    fun setUp() {
        hiltRule.inject()
        val context = ApplicationProvider.getApplicationContext<Context>()
        runBlocking {
            database.clearAllTables()
            podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = "e1",
                        podcastId = podcastId,
                        guid = "e1",
                        title = "Episode e1",
                        descriptionHtml = null,
                        link = null,
                        audioUrl = "https://example.com/e1.mp3",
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
            val file = File(context.filesDir, "downloads/pod/e1.mp3").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(10))
            }
            downloads.markDownloaded("e1", file.absolutePath, 10)
        }
    }

    @Test
    fun starOnTheDownloadsScreenOpensOptions() {
        openDownloads()

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }

        composeRule.waitUntilExactlyOneExists(hasText("Downloads options"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Delete all downloads", substring = true).assertIsDisplayed()
    }

    @Test
    fun okOnADownloadedRowOpensTheEpisodeDetail() {
        openDownloads()

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_DPAD_CENTER) }

        composeRule.waitUntilExactlyOneExists(hasText("3 Delete download"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("3 Delete download").performClick()
        composeRule.waitUntilExactlyOneExists(
            hasText("Delete the downloaded audio file? It can be downloaded again."),
            timeoutMillis = 5_000,
        )
        composeRule.onNodeWithText("Delete").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            // Room read of the download state after "3 Delete download"; the click does not pump.
            composeRule.waitForIdle()
            runBlocking { downloads.getEpisode("e1")!!.downloadState } == DownloadState.NONE.name
        }
        runBlocking { assertEquals(DownloadState.NONE.name, downloads.getEpisode("e1")!!.downloadState) }
    }

    @Test
    fun starOnADownloadedRowOffersDeletingOnlyThatEpisode() {
        seedDownloadedEpisode("e2", updatedAt = 500)
        openDownloads()
        composeRule.waitUntilExactlyOneExists(
            hasText("Storage: 20 B of", substring = true),
            timeoutMillis = 5_000,
        )

        // Focus lands on the newest download, e1. Star is the row's context action.
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }

        composeRule.waitUntilExactlyOneExists(hasText("3 Delete download"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("3 Delete download").performClick()

        composeRule.waitUntilExactlyOneExists(
            hasText("Delete the downloaded audio file? It can be downloaded again."),
            timeoutMillis = 5_000,
        )
        composeRule.onNodeWithText("Delete").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            // Room read of the download state after "3 Delete download"; the click does not pump.
            composeRule.waitForIdle()
            runBlocking { downloads.getEpisode("e1")!!.downloadState } == DownloadState.NONE.name
        }
        composeRule.waitUntilDoesNotExist(hasText("Episode e1"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Episode e2").assertIsDisplayed()
        composeRule.waitUntilExactlyOneExists(
            hasText("Storage: 10 B of", substring = true),
            timeoutMillis = 5_000,
        )

        val context = ApplicationProvider.getApplicationContext<Context>()
        runBlocking {
            assertEquals(DownloadState.DOWNLOADED.name, downloads.getEpisode("e2")!!.downloadState)
        }
        assertTrue(File(context.filesDir, "downloads/pod/e2.mp3").exists())
        assertFalse(File(context.filesDir, "downloads/pod/e1.mp3").exists())
    }

    private fun seedDownloadedEpisode(id: String, updatedAt: Long) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        runBlocking {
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
                        updatedAt = updatedAt,
                    ),
                ),
            )
            val file = File(context.filesDir, "downloads/pod/$id.mp3").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(10))
            }
            database.podcastDao().setDownloaded(id, file.absolutePath, 10, updatedAt)
        }
    }

    private fun openDownloads() {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }
        composeRule.waitUntilExactlyOneExists(hasText("More"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("4 Downloads").performClick()

        composeRule.waitUntilExactlyOneExists(hasText("Episode e1"), timeoutMillis = 5_000)
    }
}
