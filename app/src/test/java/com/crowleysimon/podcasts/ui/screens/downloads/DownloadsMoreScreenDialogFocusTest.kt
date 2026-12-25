package com.crowleysimon.podcasts.ui.screens.downloads

import android.content.Context
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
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
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowDialog
import com.crowleysimon.podcasts.testing.robots.DownloadsMoreScreenDialogFocusRobot

/**
 * The Downloads options list is behind a modal, so it must stop looking selected while the
 * Delete all confirmation owns focus. The non-v2 rule is required here: under v2 the dialog
 * window never takes focus, so its focused button cannot be observed.
 */
@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
class DownloadsMoreScreenDialogFocusTest {
    @get:Rule
    val robot = DownloadsMoreScreenDialogFocusRobot()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var downloads: DownloadRepository
    private lateinit var settings: SettingsStore

    private class NoopDownloadScheduler : DownloadScheduler {
        override fun enqueue(episodeId: String, expedited: Boolean) = Unit
        override fun cancel(episodeId: String) = Unit
    }

    private val viewModels = mutableListOf<androidx.lifecycle.ViewModel>()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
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

    private fun showScreen() {
        val downloadsViewModel = DownloadsViewModel(
            downloads = downloads,
            enqueuer = DownloadEnqueuer(downloads, NoopDownloadScheduler()),
            settings = settings,
            clock = clock,
        ).also { viewModels += it }
        val moreViewModel = DownloadsMoreViewModel(settings).also { viewModels += it }
        robot.setContent {
            DownloadsMoreScreen(
                onClose = {},
                downloadsViewModel = downloadsViewModel,
                viewModel = moreViewModel,
            )
        }
        robot.assertTextDisplayed(context.getString(R.string.title_downloads_options))
    }

    @Test
    fun `the list ring stays off while the delete all dialog is open and returns after Back`() {
        showScreen()

        robot.pressDirectionDown()
        robot.assertDeleteAllRowSelected("2 " + context.getString(R.string.downloads_delete_all))

        robot.pressDirectionCenter()

        robot.assertTextDisplayed(context.getString(R.string.downloads_delete_all_message))
        robot.assertTextFocused(context.getString(R.string.common_cancel))
        robot.assertSelectedNodeCount(0)

        robot.runOnUiThread {
            requireNotNull(ShadowDialog.getLatestDialog()) { "Delete-all dialog not found" }
                .onBackPressed()
        }
        robot.awaitAbsentText(context.getString(R.string.downloads_delete_all_message), timeoutMillis = 5_000,)

        robot.assertDeleteAllRowSelected("2 " + context.getString(R.string.downloads_delete_all))
    }
}
