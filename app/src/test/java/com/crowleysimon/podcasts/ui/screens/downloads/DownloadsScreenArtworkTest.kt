package com.crowleysimon.podcasts.ui.screens.downloads

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import com.crowleysimon.podcasts.testing.installFakeImageLoader
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.testing.testSettingsStore
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.DownloadsScreenArtworkRobot

@RunWith(RobolectricTestRunner::class)
class DownloadsScreenArtworkTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val robot = DownloadsScreenArtworkRobot()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var downloads: DownloadRepository
    private lateinit var settings: SettingsStore

    private class FakeScheduler : DownloadScheduler {
        override fun enqueue(episodeId: String, expedited: Boolean) = Unit
        override fun cancel(episodeId: String) = Unit
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        downloads = DownloadRepository(database.podcastDao(), clock, context)
        settings = testSettingsStore(context, scope)
        installFakeImageLoader(context)
    }

    private val viewModels = mutableListOf<DownloadsViewModel>()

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

    private fun setScreen() {
        val navigator = Navigator()
        val viewModel = DownloadsViewModel(
            downloads = downloads,
            enqueuer = DownloadEnqueuer(downloads, FakeScheduler()),
            settings = settings,
            clock = clock,
        ).also { viewModels += it }
        robot.setContent {
            MaterialTheme {
                DownloadsScreen(
                    navigator = navigator,
                    controller = AppController(navigator),
                    viewModel = viewModel,
                )
            }
        }
        robot.awaitExactText("Episode e1", timeoutMillis = 5_000)
    }

    private fun seedEpisode(
        id: String,
        episodeImageUrl: String? = null,
        podcastImageUrl: String? = null,
    ) {
        runBlocking {
            val podcastId = podcasts.addPodcast(
                "Show",
                "https://example.com/$id/feed",
                null,
                null,
                null,
                podcastImageUrl,
            )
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
                        imageUrl = episodeImageUrl,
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
    }

    private fun markDownloaded(id: String) {
        runBlocking {
            val file = File(context.filesDir, "downloads/pod/$id.mp3").apply {
                parentFile?.mkdirs()
                writeBytes(ByteArray(10))
            }
            downloads.markDownloaded(id, file.absolutePath, 10)
        }
    }

    private fun assertFallbackArtwork() {
        robot.assertTagDisplayed("download-artwork", useUnmergedTree = true)
        robot.assertTagDisplayed("artwork-placeholder", useUnmergedTree = true)
    }

    @Test
    fun `failed row shows fallback artwork`() {
        seedEpisode("e1")
        runBlocking { downloads.markFailed("e1", "HTTP 500") }

        setScreen()

        assertFallbackArtwork()
    }

    @Test
    fun `downloading row shows fallback artwork`() {
        seedEpisode("e1")
        runBlocking { downloads.markDownloading("e1") }

        setScreen()

        assertFallbackArtwork()
    }

    @Test
    fun `downloaded row shows fallback artwork`() {
        seedEpisode("e1")
        markDownloaded("e1")

        setScreen()

        assertFallbackArtwork()
    }

    @Test
    fun `downloaded row prefers the episode image`() {
        seedEpisode("e1", episodeImageUrl = "https://example.com/e1.jpg")
        markDownloaded("e1")

        setScreen()

        robot.assertTagDisplayed("download-artwork", useUnmergedTree = true)
        robot.assertTagAbsent("artwork-placeholder", useUnmergedTree = true)
    }

    @Test
    fun `downloaded row falls back to the podcast image`() {
        seedEpisode("e1", podcastImageUrl = "https://example.com/show.jpg")
        markDownloaded("e1")

        setScreen()

        robot.assertTagDisplayed("download-artwork", useUnmergedTree = true)
        robot.assertTagAbsent("artwork-placeholder", useUnmergedTree = true)
    }
}
