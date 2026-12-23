package com.crowleysimon.podcasts

import android.app.NotificationManager
import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.di.TestProductionBindings
import com.crowleysimon.podcasts.downloads.AutoDownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.feed.ChapterRefresher
import com.crowleysimon.podcasts.feed.FeedParser
import com.crowleysimon.podcasts.feed.PodcastFeedParser
import com.crowleysimon.podcasts.network.FeedFetcher
import com.crowleysimon.podcasts.network.HttpFeedFetcher
import com.crowleysimon.podcasts.network.NetworkStatus
import com.crowleysimon.podcasts.notifications.AndroidEpisodeNotifier
import com.crowleysimon.podcasts.notifications.EpisodeNotifier
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.MockPodcastNetworkRule
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.grantNotificationPermission
import com.crowleysimon.podcasts.testing.resetWorkManager
import com.crowleysimon.podcasts.work.RefreshRunner
import com.crowleysimon.podcasts.work.RefreshCoordinator
import com.crowleysimon.podcasts.work.RefreshWorker
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The refresh pipeline's real entry points: the worker, Home's banner and
 * summary, Show's retry, the production notifier and the production WorkManager
 * download scheduler. `MockPodcastNetworkRule` installs the real HTTP fetcher,
 * parser and runner; `TestProductionBindings` swaps the notifier and scheduler
 * off their fakes for this class only.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class RefreshPipelineFlowTest {
    @get:Rule(order = -1)
    val network = MockPodcastNetworkRule()

    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var episodes: EpisodeRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var notifier: EpisodeNotifier

    @Inject
    lateinit var chapters: ChapterRefresher

    @Inject
    lateinit var autoDownload: AutoDownloadEnqueuer

    @Inject
    lateinit var networkStatus: NetworkStatus

    @Inject
    lateinit var downloadScheduler: DownloadScheduler

    @Inject
    lateinit var refreshCoordinator: RefreshCoordinator

    @Inject
    lateinit var clock: Clock

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var podcastId: String = ""
    private var workManagerInitialized = false

    @Before
    fun setUp() {
        // One-shot production bindings, set before the graph first resolves them.
        TestProductionBindings.useRealEpisodeNotifier = true
        TestProductionBindings.useRealDownloadScheduler = true
        grantNotificationPermission()
        // WorkManager is a process singleton and other classes close its
        // database; reset it so this class gets a fresh test instance whatever
        // order the suite runs in.
        resetWorkManager()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        workManagerInitialized = true
        hiltRule.inject()
        runBlocking {
            database.clearAllTables()
            podcastId = podcasts.addPodcast(
                title = SHOW_TITLE,
                feedUrl = network.url(),
                siteUrl = null,
                descriptionHtml = null,
                author = null,
                imageUrl = null,
            )
        }
        network.useRealRefresher(realRunner())
    }

    @After
    fun tearDown() {
        TestProductionBindings.reset()
        if (workManagerInitialized) {
            WorkManagerTestInitHelper.closeWorkDatabase()
            resetWorkManager()
        }
    }

    private fun realRunner() = RefreshRunner(
        podcasts = podcasts,
        episodes = episodes,
        fetcher = HttpFeedFetcher(OkHttpClient()) as FeedFetcher,
        parser = PodcastFeedParser() as FeedParser,
        notifier = notifier,
        settings = settings,
        chapters = chapters,
        autoDownload = autoDownload,
        network = networkStatus,
        clock = clock,
    )

    // ------------------------------------------------------- BG-2: the worker

    @Test
    fun refreshWorkerDrivesTheRealRunnerIntoRoom() {
        network.enqueueFeed(
            title = "Served Show",
            items = listOf(servedItem("worker-1", "Worker episode", hoursAgo = 1)),
        )
        val runner = realRunner()
        val log = com.crowleysimon.podcasts.testing.RecordingLog()
        val worker = TestListenableWorkerBuilder<RefreshWorker>(context)
            .setWorkerFactory(
                object : WorkerFactory() {
                    override fun createWorker(
                        appContext: Context,
                        workerClassName: String,
                        workerParameters: WorkerParameters,
                    ): ListenableWorker = RefreshWorker(appContext, workerParameters, refreshCoordinator, log)
                },
            )
            .build()

        val result = runBlocking { worker.doWork() }

        assertTrue("the worker must report success, was $result", result is ListenableWorker.Result.Success)
        val stored = runBlocking { database.podcastDao().episodesForPodcast(podcastId) }
        assertEquals(listOf("Worker episode"), stored.map { it.title })
        assertEquals("success", runBlocking { podcasts.getPodcast(podcastId)!!.lastResult })
        val workerLog = log.read()
        assertTrue("worker start missing from:\n$workerLog", workerLog.contains("Refresh worker started"))
        assertTrue("worker success missing from:\n$workerLog", workerLog.contains("Refresh worker succeeded"))
    }

    // ------------------------------------------- H-7/H-8/H-9: Home banner + summary

    @Test
    fun homeBannerRefreshesThroughTheRealRunnerAndHomeShowsTheSummary() {
        seedRefreshFailed()
        network.enqueueFeed(
            title = "Served Show",
            items = listOf(
                servedItem("served-1", "Served episode one", hoursAgo = 3),
                servedItem("served-2", "Served episode two", hoursAgo = 1),
            ),
        )
        awaitHome()
        val banner = "Some shows failed to refresh — OK to retry"
        composeRule.waitUntilExactlyOneExists(hasText(banner), timeoutMillis = 5_000)
        composeRule.onNodeWithTag("home-list").assertIsFocused()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithText(banner).assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        // The summary is Home's own line (`HomeScreen.kt:266-278`), fed by the real
        // runner's real count through the banner's `refreshNow()`.
        composeRule.waitUntilExactlyOneExists(hasText("2 new · 0 failed"), timeoutMillis = 10_000)
        composeRule.waitUntilDoesNotExist(hasText(banner), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Served episode two").assertIsDisplayed()
        assertEquals(
            2,
            runBlocking { database.podcastDao().episodesForPodcast(podcastId).size },
        )
    }

    @Test
    fun downFromTheBannerReturnsFocusToTheList() {
        seedRefreshFailed()
        runBlocking {
            seedEpisode("banner-row", "Banner row episode")
        }
        // A response the mutated build would consume if Down left focus on the
        // banner and the following OK refreshed instead of opening the row.
        network.enqueueFeed(title = "Served Show", items = emptyList())
        awaitHome()
        val banner = "Some shows failed to refresh — OK to retry"
        composeRule.waitUntilExactlyOneExists(hasText(banner), timeoutMillis = 5_000)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithText(banner).assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }

        composeRule.onNodeWithText(banner).assertIsNotFocused()
        composeRule.onNodeWithTag("home-list").assertIsFocused()
        // Down handed focus back to the list: OK now opens the focused episode,
        // which is the user-visible difference from a banner that kept focus.
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntilExactlyOneExists(hasText("1 Play/Resume"), timeoutMillis = 5_000)
    }

    // ------------------------------------------------------- SH-2: Show retry

    @Test
    fun showRetryRefreshesThroughTheRealRunner() {
        seedRefreshFailed(message = "HTTP 500")
        network.enqueueFeed(
            title = "Served Show",
            items = listOf(servedItem("served-1", "Served episode one", hoursAgo = 1)),
        )
        awaitHome()
        openMoreRow(3, "Subscriptions")
        composeRule.waitUntilExactlyOneExists(hasText(SHOW_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText(SHOW_TITLE).performClick()
        composeRule.waitUntilExactlyOneExists(hasText("HTTP 500"), timeoutMillis = 5_000)

        // The Show banner is rows[0] and the list takes focus on entry, so OK
        // retries through `ShowViewModel.refreshNow()` and the real runner.
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.waitUntilExactlyOneExists(hasText("1 new · 0 failed"), timeoutMillis = 10_000)
        composeRule.waitUntilExactlyOneExists(hasText("Served episode one"), timeoutMillis = 5_000)
        assertNull(runBlocking { podcasts.getPodcast(podcastId)!!.errorMessage })
        composeRule.onNodeWithText("HTTP 500").assertDoesNotExist()
    }

    // ------------------------------------- BG-6/BG-42: the real digest notifier

    @Test
    fun refreshPostsTheDigestThroughTheRealNotifier() {
        network.enqueueFeed(
            title = "Served Show",
            items = listOf(
                servedItem("served-1", "Served episode one", hoursAgo = 3),
                servedItem("served-2", "Served episode two", hoursAgo = 1),
            ),
        )
        awaitHome()
        openMoreRow(1, "Refresh now")
        composeRule.waitUntilExactlyOneExists(hasText("2 new · 0 failed"), timeoutMillis = 10_000)

        val manager = context.getSystemService(NotificationManager::class.java)
        val texts = shadowOf(manager).allNotifications.mapNotNull {
            it.extras.getString(android.app.Notification.EXTRA_TEXT)
        }
        assertTrue(
            "the real notifier must post the digest; posted=$texts",
            texts.any { it == "2 new episodes from 1 show" },
        )
        assertNotNull(
            "the digest must create its channel",
            manager.getNotificationChannel(AndroidEpisodeNotifier.CHANNEL_ID),
        )
    }

    // --------------------------- BG-7: the production WorkManager scheduler

    @Test
    fun autoDownloadHandsTheNewestEpisodeToTheRealWorkManager() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        workManagerInitialized = true
        runBlocking {
            val podcast = podcasts.getPodcast(podcastId)!!
            database.podcastDao().upsertPodcast(
                podcast.copy(autoDownload = true, autoDownloadCount = 1),
            )
        }
        network.enqueueFeed(
            title = "Served Show",
            items = listOf(
                servedItem("served-1", "Served episode one", hoursAgo = 3),
                servedItem("served-2", "Served episode two", hoursAgo = 1),
            ),
        )
        awaitHome()
        openMoreRow(1, "Refresh now")
        composeRule.waitUntilExactlyOneExists(hasText("2 new · 0 failed"), timeoutMillis = 10_000)

        val newest = runBlocking { database.podcastDao().episodesForPodcast(podcastId) }
            .maxByOrNull { it.publishedAt ?: it.firstSeenAt }!!
        assertEquals("Served episode two", newest.title)

        val workManager = WorkManager.getInstance(context)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            workManager.getWorkInfosForUniqueWork("download-${newest.id}").get().isNotEmpty()
        }
        assertEquals(
            "exactly the newest episode, once",
            1,
            workManager.getWorkInfosForUniqueWork("download-${newest.id}").get().size,
        )
        assertEquals(
            DownloadState.QUEUED.name,
            runBlocking { database.podcastDao().getEpisode(newest.id)!!.downloadState },
        )
    }

    // ------------------------------------------------------------------ helpers

    private fun seedRefreshFailed(message: String? = null) {
        runBlocking {
            val podcast = podcasts.getPodcast(podcastId)!!
            database.podcastDao().upsertPodcast(
                podcast.copy(lastResult = "error", errorMessage = message),
            )
        }
    }

    private suspend fun seedEpisode(id: String, title: String) {
        val now = clock.millis()
        database.podcastDao().upsertEpisodes(
            listOf(
                com.crowleysimon.podcasts.data.EpisodeEntity(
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
                    publishedAt = now,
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
                    firstSeenAt = now,
                    updatedAt = now,
                ),
            ),
        )
    }

    private fun servedItem(guid: String, title: String, hoursAgo: Long = 0L) =
        MockPodcastNetworkRule.FeedItem(
            title = title,
            guid = guid,
            link = "https://served.example/${guid.substringAfter('-')}",
            audioUrl = "https://served.example/${guid.substringAfter('-')}.mp3",
            pubDate = RFC_1123.format(
                Instant.ofEpochMilli(clock.millis()).minus(hoursAgo, ChronoUnit.HOURS)
                    .atZone(ZoneOffset.UTC),
            ),
        )

    private fun awaitHome() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 10_000)
    }

    private fun openMoreRow(number: Int, label: String) {
        awaitHome()
        press(KeyEvent.KEYCODE_STAR)
        composeRule.waitUntilExactlyOneExists(hasText("$number $label", substring = true), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_0 + number)
        composeRule.waitForIdle()
    }

    private fun press(keyCode: Int) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode) }
    }

    private companion object {
        const val SHOW_TITLE = "Served Show"
        val RFC_1123: DateTimeFormatter = DateTimeFormatter.RFC_1123_DATE_TIME
    }
}
