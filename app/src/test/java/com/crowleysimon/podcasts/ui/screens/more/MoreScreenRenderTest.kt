package com.crowleysimon.podcasts.ui.screens.more

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.feed.OpmlExporter
import com.crowleysimon.podcasts.feed.OpmlImporter
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
import com.crowleysimon.podcasts.testing.FakeRefreshScheduler
import com.crowleysimon.podcasts.testing.FakeRefresher
import com.crowleysimon.podcasts.testing.pressDownUntilRowDisplayed
import com.crowleysimon.podcasts.ui.screens.opml.OpmlViewModel
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * MoreScreen itself had no render test — the existing MoreScreenTest only covers
 * the failedFeedActions helper. More is the app's main menu, so its nine numbered
 * destinations have to actually render and route.
 */
@RunWith(RobolectricTestRunner::class)
class MoreScreenRenderTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))
    private val refresher = FakeRefresher()

    private val visited = mutableListOf<String>()
    private var closed = 0

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        drainMainLooperUntil { viewModel.viewModelScope.coroutineContext[Job]?.isCompleted == true }
        runBlocking { viewModel.viewModelScope.coroutineContext[Job]?.join() }
        database.close()
    }

    private val viewModel: OpmlViewModel by lazy {
        OpmlViewModel(
            importer = OpmlImporter(podcasts),
            exporter = OpmlExporter(podcasts),
            scheduler = FakeRefreshScheduler(),
            refresher = refresher,
        )
    }

    private fun showScreen() {
        composeRule.setContent {
            MoreScreen(
                onSearch = { visited += "search" },
                onQueue = { visited += "queue" },
                onSubscriptions = { visited += "subscriptions" },
                onDownloads = { visited += "downloads" },
                onAddUrl = { visited += "addurl" },
                onSettings = { visited += "settings" },
                onClose = { closed++ },
                viewModel = viewModel,
            )
        }
        composeRule.onNodeWithText(str(R.string.title_more)).assertIsDisplayed()
    }

    private fun str(id: Int) = context.getString(id)

    @Test
    fun `the menu lists every destination numbered in order`() {
        showScreen()

        listOf(
            R.string.more_refresh_now,
            R.string.title_queue,
            R.string.title_subscriptions,
            R.string.title_downloads,
            R.string.more_add_by_url,
            R.string.more_import_opml,
            R.string.more_export_opml,
            R.string.title_settings,
            R.string.title_search,
        ).forEachIndexed { index, id ->
            composeRule.pressDownUntilRowDisplayed("${index + 1} " + str(id))
        }
    }

    @Test
    fun `activating a row navigates to that destination`() {
        showScreen()

        composeRule.onNodeWithText("2 " + str(R.string.title_queue)).performClick()

        assertEquals(listOf("queue"), visited)
    }

    @Test
    fun `refreshing reports the outcome in the status line`() {
        showScreen()

        composeRule.onNodeWithText("1 " + str(R.string.more_refresh_now)).performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) { refresher.calls == 1 }
        // RefreshSummary(0, 0) renders as "0 new · 0 failed".
        composeRule.onNodeWithText("0 new · 0 failed").assertIsDisplayed()
    }

    @Test
    fun `the hint bar is hidden on the menu`() {
        showScreen()

        composeRule.onNodeWithTag("hint-bar").assertDoesNotExist()
        composeRule.onNodeWithText(str(R.string.hint_close)).assertDoesNotExist()
    }
}
