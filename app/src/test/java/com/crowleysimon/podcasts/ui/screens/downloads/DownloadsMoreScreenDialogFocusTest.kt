package com.crowleysimon.podcasts.ui.screens.downloads

import android.content.Context
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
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

/**
 * The Downloads options list is behind a modal, so it must stop looking selected while the
 * Delete all confirmation owns focus. The non-v2 rule is required here: under v2 the dialog
 * window never takes focus, so its focused button cannot be observed.
 */
@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
class DownloadsMoreScreenDialogFocusTest {
    @get:Rule
    val composeRule = createComposeRule()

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
            storage = StorageManager(downloads, context),
            enqueuer = DownloadEnqueuer(downloads, NoopDownloadScheduler()),
            settings = settings,
            clock = clock,
        ).also { viewModels += it }
        val moreViewModel = DownloadsMoreViewModel(settings).also { viewModels += it }
        composeRule.setContent {
            DownloadsMoreScreen(
                onClose = {},
                downloadsViewModel = downloadsViewModel,
                viewModel = moreViewModel,
            )
        }
        composeRule.onNodeWithText(context.getString(R.string.title_downloads_options)).assertIsDisplayed()
    }

    private fun deleteAllRow() = composeRule.onNodeWithText(
        "2 " + context.getString(R.string.downloads_delete_all),
    )

    @Test
    fun `the list ring stays off while the delete all dialog is open and returns after Back`() {
        showScreen()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        deleteAllRow().assertIsSelected()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.onNodeWithText(context.getString(R.string.downloads_delete_all_message))
            .assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.common_cancel)).assertIsFocused()
        composeRule.onAllNodes(isSelected(), useUnmergedTree = true).assertCountEquals(0)

        composeRule.runOnUiThread {
            requireNotNull(ShadowDialog.getLatestDialog()) { "Delete-all dialog not found" }
                .onBackPressed()
        }
        composeRule.waitUntilDoesNotExist(
            hasText(context.getString(R.string.downloads_delete_all_message)),
            timeoutMillis = 5_000,
        )

        deleteAllRow().assertIsSelected()
    }
}
