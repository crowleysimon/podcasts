package com.crowleysimon.podcasts

import android.Manifest
import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.downloads.DownloadGate
import com.crowleysimon.podcasts.downloads.DownloadNotifier
import com.crowleysimon.podcasts.downloads.DownloadResult
import com.crowleysimon.podcasts.downloads.DownloadWorker
import com.crowleysimon.podcasts.downloads.Downloader
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.network.NetworkStatus
import com.crowleysimon.podcasts.network.PodcastSearchClient
import com.crowleysimon.podcasts.network.PodcastSearchResult
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.FakeDownloadNotifier
import com.crowleysimon.podcasts.testing.FakePodcastSearchClient
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.nextStartedIntent
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The system intents and runtime permissions the app raises: the episode and
 * preview share/website choosers (EP-6, PV-2), the POST_NOTIFICATIONS runtime
 * request from Preview and from Settings (PV-3, BG-43), and the download
 * worker's non-https guard (BG-11).
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class SystemIntentsPermissionsFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var episodes: EpisodeRepository

    @Inject
    lateinit var downloads: DownloadRepository

    @Inject
    lateinit var storage: StorageManager

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var network: NetworkStatus

    @Inject
    lateinit var searchClient: PodcastSearchClient

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        hiltRule.inject()
        (searchClient as FakePodcastSearchClient).results = listOf(
            PodcastSearchResult(
                collectionId = 1,
                title = "New Show",
                author = "New Author",
                feedUrl = "https://new.example/feed",
                artworkUrl = null,
                trackCount = 4,
                genre = "Tech",
                country = "USA",
            ),
        )
        runBlocking {
            database.clearAllTables()
            val podcastId = podcasts.addPodcast(
                SHOW_TITLE,
                "https://existing.example/feed",
                null,
                null,
                null,
                null,
            )
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = EPISODE_ID,
                        podcastId = podcastId,
                        guid = EPISODE_ID,
                        title = EPISODE_TITLE,
                        descriptionHtml = null,
                        link = "https://example.com/page",
                        audioUrl = "https://example.com/audio.mp3",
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

    private fun press(keyCode: Int) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode) }
    }

    private fun openMoreRow(number: Int, label: String) {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_STAR)
        composeRule.waitUntilExactlyOneExists(hasText("$number $label", substring = true), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_0 + number)
        composeRule.waitForIdle()
    }

    private fun openPreview() {
        openMoreRow(9, "Search")
        composeRule.waitUntilExactlyOneExists(hasSetTextAction(), timeoutMillis = 5_000)
        composeRule.onNode(hasSetTextAction()).performTextInput("new")
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntilExactlyOneExists(hasText("New Show"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("New Show").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("1 Subscribe"), timeoutMillis = 5_000)
    }

    private fun lastRequestedPermissions(): List<String> =
        shadowOf(composeRule.activity).lastRequestedPermission?.requestedPermissions?.toList() ?: emptyList()

    // ------------------------------------------------- EP-6: the share chooser

    @Test
    fun shareEpisodeStartsASendChooserWithTheEpisodeLink() {
        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntilExactlyOneExists(hasText("5 Share episode"), timeoutMillis = 5_000)

        composeRule.onNodeWithText("5 Share episode").performClick()
        composeRule.waitForIdle()

        val chooser = composeRule.activity.nextStartedIntent()
        assertEquals("the share must open the system chooser", Intent.ACTION_CHOOSER, chooser?.action)
        @Suppress("DEPRECATION")
        val send = chooser?.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertEquals("the chooser must wrap an ACTION_SEND", Intent.ACTION_SEND, send?.action)
        assertEquals("https://example.com/page", send?.getStringExtra(Intent.EXTRA_TEXT))
    }

    // --------------------------------- PV-2: preview website and share rows

    @Test
    fun previewWebsiteOpensTheBrowserAndShareStartsAChooser() {
        openPreview()

        composeRule.onNodeWithText("2 Open website").performClick()
        composeRule.waitForIdle()
        val website = composeRule.activity.nextStartedIntent()
        assertEquals(Intent.ACTION_VIEW, website?.action)
        assertEquals("https://new.example/feed", website?.data?.toString())

        composeRule.onNodeWithText("3 Share feed URL").performClick()
        composeRule.waitForIdle()
        val chooser = composeRule.activity.nextStartedIntent()
        assertEquals(Intent.ACTION_CHOOSER, chooser?.action)
        @Suppress("DEPRECATION")
        val send = chooser?.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertEquals(Intent.ACTION_SEND, send?.action)
        assertEquals("https://new.example/feed", send?.getStringExtra(Intent.EXTRA_TEXT))
    }

    // ------------------------------------- PV-3/BG-43: the runtime permission

    @Test
    fun subscribingFromPreviewRequestsNotificationPermissionWhenDenied() {
        openPreview()

        composeRule.onNodeWithText("1 Subscribe").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.waitForIdle()
            runBlocking { podcasts.getPodcastByUrl("https://new.example/feed") } != null
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            lastRequestedPermissions().contains(Manifest.permission.POST_NOTIFICATIONS)
        }

        assertTrue(
            "subscribing with the permission denied must launch the runtime request, got ${lastRequestedPermissions()}",
            lastRequestedPermissions().contains(Manifest.permission.POST_NOTIFICATIONS),
        )
    }

    @Test
    fun settingsNotificationsRowRequestsPermissionWhenDenied() {
        openMoreRow(8, "Settings")
        composeRule.waitUntilExactlyOneExists(hasText("Theme: ", substring = true), timeoutMillis = 5_000)

        // The flag defaults on, so the first OK turns it off, and the second
        // press finds the permission denied and launches the request.
        composeRule.onNodeWithText("Notifications: On").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Notifications: Off"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Notifications: Off").performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            lastRequestedPermissions().contains(Manifest.permission.POST_NOTIFICATIONS)
        }
        assertTrue(
            "enabling notifications without the permission must request it, got ${lastRequestedPermissions()}",
            lastRequestedPermissions().contains(Manifest.permission.POST_NOTIFICATIONS),
        )
    }

    // ------------------------------------------- BG-11: the worker https guard

    private class CountingDownloader : Downloader {
        var calls = 0

        override suspend fun download(
            episode: EpisodeEntity,
            onProgress: suspend (downloaded: Long, total: Long?) -> Unit,
        ): DownloadResult {
            calls++
            return DownloadResult.Failure("download must not have been attempted", retryable = false)
        }
    }

    @Test
    fun downloadWorkerRejectsANonHttpsEpisodeWithoutDownloading() {
        val insecureId = "insecure-episode"
        runBlocking {
            val podcastId = database.podcastDao().activePodcasts().first().id
            database.podcastDao().upsertEpisodes(
                listOf(
                    com.crowleysimon.podcasts.data.EpisodeEntity(
                        id = insecureId,
                        podcastId = podcastId,
                        guid = insecureId,
                        title = "Insecure episode",
                        descriptionHtml = null,
                        link = null,
                        audioUrl = "http://insecure.example/audio.mp3",
                        audioLengthBytes = null,
                        audioMimeType = "audio/mpeg",
                        durationSeconds = 600,
                        publishedAt = 2_000,
                        imageUrl = null,
                        seasonNumber = null,
                        episodeNumber = null,
                        chaptersUrl = null,
                        played = false,
                        playedAt = null,
                        playbackPositionMs = 0,
                        lastPlayedAt = null,
                        speedOverride = null,
                        downloadState = DownloadState.QUEUED.name,
                        downloadPath = null,
                        downloadedBytes = 0,
                        downloadTotalBytes = null,
                        downloadError = null,
                        firstSeenAt = 2_000,
                        updatedAt = 2_000,
                    ),
                ),
            )
        }
        val downloader = CountingDownloader()
        val worker = TestListenableWorkerBuilder<DownloadWorker>(context)
            .setInputData(workDataOf(DownloadWorker.KEY_EPISODE_ID to insecureId))
            .setWorkerFactory(
                object : WorkerFactory() {
                    override fun createWorker(
                        appContext: Context,
                        workerClassName: String,
                        workerParameters: WorkerParameters,
                    ): ListenableWorker = DownloadWorker(
                        appContext,
                        workerParameters,
                        downloads,
                        episodes,
                        downloader,
                        DownloadGate(),
                        FakeDownloadNotifier(appContext) as DownloadNotifier,
                        storage,
                        settings,
                        network,
                    )
                },
            )
            .build()

        val result = runBlocking { worker.doWork() }

        assertTrue("the guard must fail the work, was $result", result is ListenableWorker.Result.Failure)
        assertEquals("no download may be attempted", 0, downloader.calls)
        assertEquals(
            DownloadState.FAILED.name,
            runBlocking { database.podcastDao().getEpisode(insecureId)?.downloadState },
        )
        assertEquals(
            "Insecure URL",
            runBlocking { database.podcastDao().getEpisode(insecureId)?.downloadError },
        )
    }

    private companion object {
        const val SHOW_TITLE = "Existing Show"
        const val EPISODE_ID = "intents-episode"
        const val EPISODE_TITLE = "Intents episode"
    }
}
