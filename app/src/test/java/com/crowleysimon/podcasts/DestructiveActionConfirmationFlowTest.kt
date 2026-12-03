package com.crowleysimon.podcasts

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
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
import kotlinx.coroutines.flow.first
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

/**
 * Mark all played and a single Delete download are destructive actions that Back
 * cannot undo. Both have to stop at a confirmation, and Cancel has to leave the
 * persisted show and download state exactly as it was.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class DestructiveActionConfirmationFlowTest {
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

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private var podcastId: String = ""
    private lateinit var downloadFile: File

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            database.clearAllTables()
            podcastId = podcasts.addPodcast(
                title = SHOW_TITLE,
                feedUrl = "https://example.com/feed",
                siteUrl = null,
                descriptionHtml = null,
                author = null,
                imageUrl = null,
            )
            database.podcastDao().upsertEpisodes(
                listOf(
                    episode(EPISODE_ID, EPISODE_TITLE),
                    episode(OTHER_EPISODE_ID, OTHER_EPISODE_TITLE),
                ),
            )
            downloadFile = File(context.filesDir, "downloads/$podcastId/$EPISODE_ID.mp3").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(10))
            }
            downloads.markDownloaded(EPISODE_ID, downloadFile.absolutePath, downloadFile.length())
        }
    }

    @Test
    fun cancelLeavesPlayedAndDownloadStateUnchangedUntilConfirmed() {
        openShowOptions()

        composeRule.onNodeWithText("6 Mark all played").performClick()
        composeRule.waitUntilExactlyOneExists(
            hasText(MARK_ALL_MESSAGE),
            timeoutMillis = 5_000,
        )
        assertEquals("opening the confirmation must not mark anything played", 2, unplayedCount())

        composeRule.onNode(
            hasText(CANCEL) and hasAnyAncestor(isDialog()),
        ).performClick()
        composeRule.waitUntilDoesNotExist(hasText(MARK_ALL_MESSAGE), timeoutMillis = 5_000)
        assertEquals("Cancel must leave the unplayed count unchanged", 2, unplayedCount())

        composeRule.onNodeWithText("6 Mark all played").performClick()
        composeRule.waitUntilExactlyOneExists(
            hasText(MARK_ALL_MESSAGE),
            timeoutMillis = 5_000,
        )
        composeRule.onNode(
            hasText(MARK_ALL_CONFIRM) and hasAnyAncestor(isDialog()),
        ).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.waitForIdle()
            unplayedCount() == 0
        }
        assertEquals("confirming Mark all played must clear the unplayed count", 0, unplayedCount())
        composeRule.waitUntilDoesNotExist(hasText(MARK_ALL_MESSAGE), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_BACK)
        composeRule.waitUntilExactlyOneExists(hasText("Filter: All"), timeoutMillis = 5_000)
        composeRule.onNodeWithText(EPISODE_TITLE, substring = true).performClick()
        composeRule.waitUntilExactlyOneExists(hasText("1 Play/Resume"), timeoutMillis = 5_000)

        composeRule.onNodeWithText("3 Delete download").performClick()
        composeRule.waitUntilExactlyOneExists(
            hasText(DELETE_DOWNLOAD_MESSAGE),
            timeoutMillis = 5_000,
        )
        assertEquals(
            "opening the confirmation must keep the download",
            DownloadState.DOWNLOADED.name,
            downloadedState(),
        )
        composeRule.onNode(
            hasText(CANCEL) and hasAnyAncestor(isDialog()),
        ).performClick()
        composeRule.waitUntilDoesNotExist(hasText(DELETE_DOWNLOAD_MESSAGE), timeoutMillis = 5_000)
        assertEquals("Cancel must keep the download state", DownloadState.DOWNLOADED.name, downloadedState())
        assertTrue("Cancel must keep the downloaded file", downloadFile.exists())

        composeRule.onNodeWithText("3 Delete download").performClick()
        composeRule.waitUntilExactlyOneExists(
            hasText(DELETE_DOWNLOAD_MESSAGE),
            timeoutMillis = 5_000,
        )
        composeRule.onNode(
            hasText(DELETE_DOWNLOAD_CONFIRM) and hasAnyAncestor(isDialog()),
        ).performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.waitForIdle()
            downloadedState() == DownloadState.NONE.name && !downloadFile.exists()
        }
        assertEquals("confirming Delete download must reset the state", DownloadState.NONE.name, downloadedState())
        assertFalse("confirming Delete download must delete the file", downloadFile.exists())
    }

    private fun unplayedCount(): Int = runBlocking {
        podcasts.observePodcastsWithCounts().first().single { it.podcast.id == podcastId }.unplayedCount
    }

    private fun downloadedState(): String = runBlocking {
        downloads.getEpisode(EPISODE_ID)!!.downloadState
    }

    private fun openShowOptions() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 10_000)
        press(KeyEvent.KEYCODE_STAR)
        composeRule.waitUntilExactlyOneExists(hasText("3 Subscriptions"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("3 Subscriptions").performClick()
        composeRule.waitUntilExactlyOneExists(hasText(SHOW_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText(SHOW_TITLE).performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Filter: All"), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_STAR)
        composeRule.waitUntilExactlyOneExists(hasText("Show options"), timeoutMillis = 5_000)
    }

    private fun press(keyCode: Int) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode) }
    }

    private fun episode(id: String, title: String) = EpisodeEntity(
        id = id,
        podcastId = podcastId,
        guid = id,
        title = title,
        descriptionHtml = null,
        link = null,
        audioUrl = "https://example.com/$id.mp3",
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
    )

    private companion object {
        const val SHOW_TITLE = "Confirmation Show"
        const val EPISODE_ID = "confirmation-episode"
        const val EPISODE_TITLE = "Confirmation episode"
        const val OTHER_EPISODE_ID = "other-episode"
        const val OTHER_EPISODE_TITLE = "Other episode"
        const val CANCEL = "Cancel"
        const val MARK_ALL_MESSAGE = "Mark every episode in Confirmation Show as played?"
        const val MARK_ALL_CONFIRM = "Mark all"
        const val DELETE_DOWNLOAD_MESSAGE =
            "Delete the downloaded audio file? It can be downloaded again."
        const val DELETE_DOWNLOAD_CONFIRM = "Delete"
    }
}
