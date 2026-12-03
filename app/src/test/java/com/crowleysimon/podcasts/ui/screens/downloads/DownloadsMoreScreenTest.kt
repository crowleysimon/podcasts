package com.crowleysimon.podcasts.ui.screens.downloads

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.testSettingsStore
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows

/**
 * DownloadsMoreScreen had no render test. It is where the auto-cleanup switch
 * and the delete-everything confirmation live, and delete-all is destructive
 * enough that the confirm step has to be proven to exist.
 */
@RunWith(RobolectricTestRunner::class)
class DownloadsMoreScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var downloads: DownloadRepository
    private lateinit var settings: SettingsStore

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class NoopDownloadScheduler : DownloadScheduler {
        override fun enqueue(episodeId: String, expedited: Boolean) = Unit
        override fun cancel(episodeId: String) = Unit
    }

    private val viewModels = mutableListOf<androidx.lifecycle.ViewModel>()
    private var closed = 0

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
        downloads = DownloadRepository(database.podcastDao(), clock, context)
        settings = testSettingsStore(context, scope)
    }

    @After
    fun tearDown() {
        viewModels.forEach { it.viewModelScope.cancel() }
        drainMainLooperUntil { viewModels.all { it.viewModelScope.coroutineContext[Job]?.isCompleted == true } }
        runBlocking {
            viewModels.forEach { it.viewModelScope.coroutineContext[Job]?.join() }
        }
        scope.cancel()
        database.close()
    }

    /**
     * Cancelling a coroutine that is suspended on Dispatchers.Main only completes
     * once the main looper runs its continuation, and the test thread *is* the
     * main looper, so a plain join would deadlock. Pump the looper instead.
     */
    private fun drainMainLooperUntil(condition: () -> Boolean) {
        val looper = Shadows.shadowOf(Looper.getMainLooper())
        repeat(100) {
            if (condition()) return
            looper.idle()
            Thread.sleep(5)
        }
    }

    private fun showScreen() {
        val downloadsViewModel = DownloadsViewModel(
            downloads = downloads,
            storage = StorageManager(downloads, context),
            enqueuer = DownloadEnqueuer(downloads, NoopDownloadScheduler()),
            settings = settings,
            clock = clock,
        ).also { viewModels += it }
        val moreViewModel = DownloadsMoreViewModel(settings).also { viewModels += it }
        composeRule.setContent {
            DownloadsMoreScreen(
                onClose = { closed++ },
                downloadsViewModel = downloadsViewModel,
                viewModel = moreViewModel,
            )
        }
        composeRule.onNodeWithText(str(R.string.title_downloads_options)).assertIsDisplayed()
    }

    private fun str(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    @Test
    fun `the two options are numbered and the hint bar is hidden`() {
        showScreen()

        composeRule.onNodeWithText(
            "1 " + context.getString(R.string.settings_auto_cleanup, context.getString(R.string.common_on)),
        ).assertIsDisplayed()
        composeRule.onNodeWithText("2 " + str(R.string.downloads_delete_all)).assertIsDisplayed()
        composeRule.onNodeWithTag("hint-bar").assertDoesNotExist()
        composeRule.onNodeWithText(str(R.string.hint_close)).assertDoesNotExist()
    }

    @Test
    fun `activating the auto-cleanup row turns it off`() {
        showScreen()

        composeRule.onNodeWithText(
            "1 " + context.getString(R.string.settings_auto_cleanup, context.getString(R.string.common_on)),
        ).performClick()

        composeRule.waitUntilExactlyOneExists(
            hasText(
                "1 " + context.getString(
                    R.string.settings_auto_cleanup,
                    context.getString(R.string.common_off),
                ),
            ),
            timeoutMillis = 5_000,
        )
        runBlocking {
            assertEquals(false, settings.autoCleanupPlayed.first())
        }
    }

    @Test
    fun `delete all asks first and cancelling keeps the downloads`() {
        val file = seedDownloadedEpisode()
        showScreen()

        composeRule.onNodeWithText("2 " + str(R.string.downloads_delete_all)).performClick()

        composeRule.onNodeWithText(str(R.string.downloads_delete_all_message)).assertIsDisplayed()
        composeRule.onNodeWithText(str(R.string.common_cancel)).performClick()

        composeRule.onNodeWithText(str(R.string.downloads_delete_all_message)).assertDoesNotExist()
        assertEquals(DownloadState.DOWNLOADED.name, runBlocking { episodes.getEpisode("e1") }!!.downloadState)
        assertTrue(file.exists())
    }

    @Test
    fun `confirming delete all removes the downloaded files`() {
        val file = seedDownloadedEpisode()
        showScreen()

        composeRule.onNodeWithText("2 " + str(R.string.downloads_delete_all)).performClick()
        composeRule.onNodeWithText(str(R.string.downloads_delete_all_confirm)).performClick()

        composeRule.waitUntil(5_000) { !file.exists() }
        assertEquals(DownloadState.NONE.name, runBlocking { episodes.getEpisode("e1") }!!.downloadState)
    }

    private fun seedDownloadedEpisode(): File {
        val file = File(context.filesDir, "downloads/pod/e1.mp3")
        runBlocking {
            val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = "e1",
                        podcastId = podcastId,
                        guid = "e1",
                        title = "Downloaded episode",
                        descriptionHtml = null,
                        link = null,
                        audioUrl = "https://example.com/e1.mp3",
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
                    ),
                ),
            )
            file.parentFile?.mkdirs()
            file.writeBytes(ByteArray(10))
            downloads.markDownloaded("e1", file.absolutePath, 10)
        }
        return file
    }
}
