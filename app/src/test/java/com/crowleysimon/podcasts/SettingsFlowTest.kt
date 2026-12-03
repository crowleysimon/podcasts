package com.crowleysimon.podcasts

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.di.TestProductionBindings
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.RealSchedulerTestApp_Application
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.work.WorkManagerRefreshScheduler
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import javax.inject.Inject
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
import org.robolectric.annotation.Config

/**
 * Every Settings row's persist→effect chain through the real screen, the real
 * DataStore and the production WorkManager refresh scheduler (SE-4, 5, 6, 8–16,
 * 18). SE-17 (Stats navigation) is covered by `GlobalKeyScreensFlowTest`;
 * SE-14/15's service application half is JVM-unobservable (BG-36) and stays
 * harness-limited.
 *
 * Row order on entry: 0 theme, 1 hint bar, 2 refresh, 3 Wi-Fi, 4 notifications,
 * 5 auto-download, 6 auto-cleanup, 7 smart download, 8 cap, 9 speed, 10 skip
 * back, 11 skip forward, 12 skip silence, 13 volume boost, 14 cache.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(
    application = RealSchedulerTestApp_Application::class,
    sdk = [34],
    qualifiers = "w360dp-h800dp",
)
class SettingsFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var database: PodcastsDatabase

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            database.clearAllTables()
            podcasts.addPodcast("Settings Show", "https://example.com/feed", null, null, null, null)
        }
    }

    @After
    fun tearDown() {
        TestProductionBindings.reset()
    }

    private fun openSettings() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }
        composeRule.waitUntilExactlyOneExists(hasText("8 Settings", substring = true), timeoutMillis = 5_000)
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_8) }
        composeRule.waitUntilExactlyOneExists(hasText("Theme: ", substring = true), timeoutMillis = 5_000)
    }

    private fun down(times: Int) {
        repeat(times) { composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) } }
    }

    private fun up() {
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
    }

    private fun right() {
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
    }

    private fun center() {
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    }

    private fun awaitText(text: String, substring: Boolean = false) {
        composeRule.waitUntilExactlyOneExists(hasText(text, substring = substring), timeoutMillis = 5_000)
    }

    private fun periodicWork(): WorkInfo? =
        WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(WorkManagerRefreshScheduler.WORK_NAME)
            .get()
            .firstOrNull()

    private fun awaitPeriodic(check: (WorkInfo?) -> Boolean) {
        composeRule.waitUntil(timeoutMillis = 10_000) { check(periodicWork()) }
    }

    // ------------------------------------------------------------ SE-4 / SE-5

    @Test
    fun refreshIntervalPersistsAndReschedulesThePeriodicWork() {
        openSettings()
        down(2)
        right()

        awaitText("Refresh interval: 120", substring = true)
        assertTrue(runBlocking { settings.refreshIntervalMinutes.first() } == 120)
        awaitPeriodic { it?.periodicityInfo?.repeatIntervalMillis == 120L * 60_000 }
    }

    @Test
    fun wifiOnlyPersistsAndConstrainsThePeriodicWork() {
        openSettings()
        down(3)
        right()

        awaitText("Wi-Fi only: On")
        assertTrue(runBlocking { settings.wifiOnly.first() })
        awaitPeriodic { it?.constraints?.requiredNetworkType == NetworkType.UNMETERED }
    }

    // ----------------------------------------------------------------- SE-6

    @Test
    fun notificationsTogglePersistsAndShowsTheBlockedBanner() {
        openSettings()
        down(4)
        center()

        awaitText("Notifications: Off")
        assertTrue(!runBlocking { settings.notificationsEnabled.first() })
        // The blocked row is inserted at the top of the list; walk back up to it
        // (the list is scrolled to the selected Notifications row).
        repeat(4) { up() }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runCatching {
                composeRule.onNodeWithText("Notifications are off in system settings — OK to open")
                    .assertIsDisplayed()
            }.isSuccess
        }
    }

    // ------------------------------------------------------------ SE-8..SE-13

    @Test
    fun autoDownloadCountPersists() {
        openSettings()
        down(5)
        right()

        awaitText("Auto-download count: 5")
        assertEquals(5, runBlocking { settings.autoDownloadCount.first() })
    }

    @Test
    fun autoCleanupPersists() {
        openSettings()
        down(6)
        center()

        awaitText("Auto-cleanup played downloads: Off")
        assertTrue(!runBlocking { settings.autoCleanupPlayed.first() })
    }

    @Test
    fun smartDownloadPersists() {
        openSettings()
        down(7)
        center()

        awaitText("Smart download: On")
        assertTrue(runBlocking { settings.smartDownload.first() })
    }

    @Test
    fun storageCapPersists() {
        openSettings()
        down(8)
        right()

        awaitText("Storage cap: 4.0 GB")
        assertEquals(4L * 1024 * 1024 * 1024, runBlocking { settings.storageCapBytes.first() })
    }

    @Test
    fun defaultSpeedPersists() {
        openSettings()
        down(9)
        right()

        awaitText("Default speed: 1.05×")
        assertEquals(1.05f, runBlocking { settings.defaultSpeed.first() }, 0.001f)
    }

    @Test
    fun skipBackAndForwardPersist() {
        openSettings()
        down(10)
        right()
        awaitText("Skip back: 15 s")
        assertEquals(15, runBlocking { settings.skipBackSeconds.first() })

        down(1)
        right()
        awaitText("Skip forward: 45 s")
        assertEquals(45, runBlocking { settings.skipForwardSeconds.first() })
    }

    // ----------------------------------------------------------- SE-14..SE-18

    @Test
    fun skipSilencePersists() {
        openSettings()
        down(12)
        center()

        awaitText("Skip silence: On")
        assertTrue(runBlocking { settings.skipSilence.first() })
    }

    @Test
    fun volumeBoostPersists() {
        openSettings()
        down(13)
        center()

        awaitText("Volume boost: On")
        assertTrue(runBlocking { settings.volumeBoost.first() })
    }

    @Test
    fun clearCacheShowsTheStatusLine() {
        openSettings()
        down(14)
        center()

        awaitText("Cache cleared")
        composeRule.onNodeWithText("Cache cleared").assertIsDisplayed()
    }

    @Test
    fun overCapUnplayedDownloadsShowThePausedBanner() {
        runBlocking {
            settings.setStorageCapBytes(500L * 1024 * 1024)
            val podcastId = database.podcastDao().activePodcasts().first().id
            database.podcastDao().upsertEpisodes(
                listOf(
                    downloadedEpisode("cap-a", podcastId, 400L * 1024 * 1024),
                    downloadedEpisode("cap-b", podcastId, 400L * 1024 * 1024),
                ),
            )
        }
        openSettings()

        awaitText("Auto-download paused: storage cap reached with only unplayed downloads")
    }

    private fun downloadedEpisode(id: String, podcastId: String, bytes: Long) = EpisodeEntity(
        id = id,
        podcastId = podcastId,
        guid = id,
        title = id,
        descriptionHtml = null,
        link = null,
        audioUrl = "https://example.com/$id.mp3",
        audioLengthBytes = bytes,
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
        downloadState = DownloadState.DOWNLOADED.name,
        downloadPath = "/tmp/$id.mp3",
        downloadedBytes = bytes,
        downloadTotalBytes = bytes,
        downloadError = null,
        firstSeenAt = 1_000,
        updatedAt = 1_000,
    )
}
