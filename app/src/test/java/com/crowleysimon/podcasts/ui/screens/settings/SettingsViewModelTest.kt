package com.crowleysimon.podcasts.ui.screens.settings

import androidx.lifecycle.viewModelScope
import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.notifications.NotificationPermission
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.settings.ThemeMode
import com.crowleysimon.podcasts.settings.HintBarStyle
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import com.crowleysimon.podcasts.work.RefreshScheduler
import com.crowleysimon.podcasts.testing.testDiagnosticsExporter
import com.crowleysimon.podcasts.testing.testSettingsStore
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import java.io.ByteArrayOutputStream
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class SettingsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var scope: CoroutineScope
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var downloads: DownloadRepository
    private lateinit var settings: SettingsStore

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class RecordingScheduler : RefreshScheduler {
        var periodic = 0
        override fun schedulePeriodic() {
            periodic++
        }

        override fun refreshNow() = Unit
    }

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        downloads = DownloadRepository(database.podcastDao(), clock, context)
        settings = testSettingsStore(context, scope)
    }

    private val viewModels = mutableListOf<SettingsViewModel>()

    @After
    fun tearDown() {
        runBlocking {
            viewModels.forEach { vm ->
                vm.viewModelScope.cancel()
                vm.viewModelScope.coroutineContext[Job]?.join()
            }
        }
        scope.cancel()
        database.close()
    }

    private class FakePermission(var granted: Boolean = false) : NotificationPermission {
        override fun isGranted(): Boolean = granted
    }

    private fun viewModel(
        scheduler: RefreshScheduler = RecordingScheduler(),
        permission: NotificationPermission = FakePermission(),
    ): SettingsViewModel =
        SettingsViewModel(
            settings = settings,
            downloads = downloads,
            imageLoader = ImageLoader.Builder(ApplicationProvider.getApplicationContext<Context>()).build(),
            scheduler = scheduler,
            permission = permission,
            diagnostics = testDiagnosticsExporter(context, database, settings, clock, scope),
            clock = clock,
        ).also { viewModels += it }

    private suspend fun seedDownloaded(id: String, bytes: Int, played: Boolean) {
        val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = id,
                    podcastId = podcastId,
                    guid = id,
                    title = id,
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
                    played = played,
                    playedAt = if (played) 1_000 else null,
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
        downloads.markDownloaded(id, "/tmp/$id.mp3", bytes.toLong())
    }

    @Test
    fun `theme and refresh interval cycle and persist`() = runTest {
        val scheduler = RecordingScheduler()
        val vm = viewModel(scheduler)
        kotlinx.coroutines.delay(50)

        vm.cycleTheme()
        kotlinx.coroutines.delay(50)
        assertEquals(ThemeMode.LIGHT, settings.themeMode.first())

        vm.cycleRefreshInterval()
        kotlinx.coroutines.delay(50)
        assertEquals(120, settings.refreshIntervalMinutes.first())
        assertEquals(1, scheduler.periodic)
    }

    @Test
    fun `hint bar style cycles forwards and backwards`() = runTest {
        val vm = viewModel()
        kotlinx.coroutines.delay(50)

        vm.cycleHintBarStyle(direction = 1)
        kotlinx.coroutines.delay(50)
        assertEquals(HintBarStyle.COMPACT, settings.hintBarStyle.first())

        vm.cycleHintBarStyle(direction = 1)
        kotlinx.coroutines.delay(50)
        assertEquals(HintBarStyle.OFF, settings.hintBarStyle.first())

        vm.cycleHintBarStyle(direction = 1)
        kotlinx.coroutines.delay(50)
        assertEquals(HintBarStyle.DEFAULT, settings.hintBarStyle.first())

        vm.cycleHintBarStyle(direction = -1)
        kotlinx.coroutines.delay(50)
        assertEquals(HintBarStyle.OFF, settings.hintBarStyle.first())
    }

    @Test
    fun `playback toggles persist`() = runTest {        val vm = viewModel()
        kotlinx.coroutines.delay(50)

        vm.toggleSkipSilence()
        vm.toggleVolumeBoost()
        vm.cycleDefaultSpeed()
        kotlinx.coroutines.delay(50)

        assertEquals(true, settings.skipSilence.first())
        assertEquals(true, settings.volumeBoost.first())
        assertEquals(1.05f, settings.defaultSpeed.first())
    }

    @Test
    fun `default speed cycles both ways`() = runTest {
        val vm = viewModel()
        kotlinx.coroutines.delay(50)

        vm.cycleDefaultSpeed(direction = 1)
        kotlinx.coroutines.delay(50)
        assertEquals(1.05f, settings.defaultSpeed.first())

        vm.cycleDefaultSpeed(direction = -1)
        kotlinx.coroutines.delay(50)
        assertEquals(1.00f, settings.defaultSpeed.first())
    }

    @Test
    fun `storage cap cycles backwards with wraparound`() = runTest {
        val vm = viewModel()
        kotlinx.coroutines.delay(50)

        vm.cycleStorageCap(direction = -1)
        kotlinx.coroutines.delay(50)

        assertEquals(1L * 1024 * 1024 * 1024, settings.storageCapBytes.first())
    }

    @Test
    fun `storage cap cycles through the presets`() = runTest {
        val vm = viewModel()
        kotlinx.coroutines.delay(50)

        vm.cycleStorageCap()
        kotlinx.coroutines.delay(50)

        assertEquals(4L * 1024 * 1024 * 1024, settings.storageCapBytes.first())
        assertTrue(vm.storageCapBytes.value > 0)
    }

    @Test
    fun `a cap lowered under played downloads does not show the pause banner`() = runTest {
        seedDownloaded("unplayed", bytes = 600, played = false)
        val vm = viewModel()
        settings.setStorageCapBytes(100)
        assertTrue(vm.storagePaused.first { it })

        seedDownloaded("played", bytes = 600, played = true)
        assertFalse(vm.storagePaused.first { !it })
    }

    @Test
    fun `notifications are blocked when disabled and the permission is denied`() = runTest {
        val vm = viewModel()

        settings.setNotificationsEnabled(false)

        assertTrue(vm.notificationsBlocked.first { it })
    }

    @Test
    fun `notifications are not blocked when the permission is granted`() = runTest {
        val vm = viewModel(permission = FakePermission(granted = true))

        settings.setNotificationsEnabled(false)
        kotlinx.coroutines.delay(50)

        assertFalse(vm.notificationsBlocked.value)
    }

    @Test
    fun `a permission granted in system settings clears the banner on resume`() = runTest {
        val permission = FakePermission(granted = false)
        val vm = viewModel(permission = permission)
        settings.setNotificationsEnabled(false)
        assertTrue(vm.notificationsBlocked.first { it })

        permission.granted = true
        vm.refreshSystemPermission()

        assertFalse(vm.notificationsBlocked.first { !it })
    }

    @Test
    fun `the notifications toggle persists and clears the blocked state`() = runTest {
        val vm = viewModel()

        vm.setNotificationsEnabled(false)
        assertTrue(vm.notificationsBlocked.first { it })

        vm.setNotificationsEnabled(true)
        assertFalse(vm.notificationsBlocked.first { !it })
        assertEquals(true, settings.notificationsEnabled.first())
    }

    @Test
    fun `auto download count cycles through the presets`() = runTest {
        val vm = viewModel()
        kotlinx.coroutines.delay(50)

        vm.cycleAutoDownloadCount()
        kotlinx.coroutines.delay(50)

        assertEquals(5, settings.autoDownloadCount.first())
        assertEquals(5, vm.autoDownloadCount.value)
    }

    @Test
    fun `auto cleanup toggles and persists`() = runTest {
        val vm = viewModel()
        kotlinx.coroutines.delay(50)

        vm.toggleAutoCleanupPlayed()
        kotlinx.coroutines.delay(50)

        assertEquals(false, settings.autoCleanupPlayed.first())
        assertFalse(vm.autoCleanupPlayed.value)
    }

    @Test
    fun `clear cache clears the Coil cache and reports success`() = runTest {
        val vm = viewModel()
        kotlinx.coroutines.delay(50)

        vm.clearCache()

        assertEquals("Cache cleared", vm.status.first { it != null })
    }

    @Test
    fun `skip values cycle through the presets and persist`() = runTest {
        val vm = viewModel()
        kotlinx.coroutines.delay(50)

        vm.cycleSkipBack()
        vm.cycleSkipForward()
        kotlinx.coroutines.delay(50)

        assertEquals(15, settings.skipBackSeconds.first())
        assertEquals(45, settings.skipForwardSeconds.first())
    }

    @Test
    fun `suggested log filename uses the clock timestamp`() {
        assertEquals("podcasts-logs-20260913-100000.txt", viewModel().suggestedLogFileName())
    }

    @Test
    fun `export logs writes a diagnostics report and reports success`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = viewModel()
        val output = ByteArrayOutputStream()
        val uri = Uri.parse("content://test/podcasts-logs.txt")
        shadowOf(context.contentResolver).registerOutputStream(uri, output)

        vm.exportLogs(context.contentResolver, uri)

        assertEquals("Logs exported", vm.status.first { it != null })
        assertTrue(vm.statusOk.value)
        val report = output.toString()
        assertTrue("report missing header:\n$report", report.contains("=== Podcasts diagnostics ==="))
        assertTrue("report missing event log:\n$report", report.contains("Event log:"))
    }

    @Test
    fun `export logs reports failure when the target cannot be written`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val vm = viewModel()

        vm.exportLogs(context.contentResolver, Uri.parse("content://test/missing/podcasts-logs.txt"))

        assertEquals("Export failed", vm.status.first { it != null })
        assertFalse(vm.statusOk.value)
    }
}
