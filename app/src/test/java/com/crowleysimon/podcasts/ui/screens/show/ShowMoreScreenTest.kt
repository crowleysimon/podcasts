package com.crowleysimon.podcasts.ui.screens.show

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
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
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
import com.crowleysimon.podcasts.testing.FakeRefresher
import com.crowleysimon.podcasts.testing.testSettingsStore
import com.crowleysimon.podcasts.testing.pressDownUntilRowDisplayed
import com.crowleysimon.podcasts.work.RefreshSummary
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
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * ShowMoreScreen had no render test. It is the whole per-show settings surface,
 * so its nine rows and the unsubscribe confirmation have to render.
 */
@RunWith(RobolectricTestRunner::class)
class ShowMoreScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var settings: SettingsStore

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))
    private val refresher = FakeRefresher()

    private class NoopDownloadScheduler : DownloadScheduler {
        override fun enqueue(episodeId: String, expedited: Boolean) = Unit
        override fun cancel(episodeId: String) = Unit
    }

    private val viewModels = mutableListOf<ShowViewModel>()
    private var closed = 0
    private var unsubscribed = 0

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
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

    private fun seedShow(): String = runBlocking {
        val podcastId = podcasts.addPodcast(
            title = SHOW_TITLE,
            feedUrl = "https://example.com/feed",
            siteUrl = "https://example.com",
            descriptionHtml = null,
            author = null,
            imageUrl = null,
        )
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = "e1",
                    podcastId = podcastId,
                    guid = "e1",
                    title = "Only episode",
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
        podcastId
    }

    private fun showScreen(podcastId: String) {
        val connection = PlaybackConnection(context, scope)
        val downloads = DownloadRepository(database.podcastDao(), clock, context)
        val viewModel = ShowViewModel(
            podcasts = podcasts,
            episodes = episodes,
            refresher = refresher,
            coordinator = PlaybackCoordinator(
                connection,
                QueueRepository(database.podcastDao(), clock),
                episodes,
                settings,
            ),
            enqueuer = DownloadEnqueuer(downloads, NoopDownloadScheduler()),
            storage = StorageManager(downloads, context),
            clock = clock,
        ).also { viewModels += it }
        composeRule.setContent {
            ShowMoreScreen(
                podcastId = podcastId,
                onClose = { closed++ },
                onUnsubscribed = { unsubscribed++ },
                viewModel = viewModel,
            )
        }
        composeRule.waitUntilExactlyOneExists(
            hasText(SHOW_TITLE, substring = true),
            timeoutMillis = 5_000,
        )
    }

    private fun str(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    @Test
    fun `the header names the options screen and the show`() {
        showScreen(seedShow())

        composeRule.onNodeWithText(str(R.string.title_show_options)).assertIsDisplayed()
        // ScreenHeader renders the subtitle with a two-space separator, which the
        // semantics tree keeps, so the expected text has to include it.
        composeRule.onNodeWithText("  $SHOW_TITLE").assertIsDisplayed()
    }

    @Test
    fun `every action is numbered in order`() {
        showScreen(seedShow())

        listOf(
            "1 " + str(R.string.show_more_refresh),
            // A default show has autoDownloadCount 3, so OK offers the next step, 5.
            "2 " + str(R.string.show_more_auto_download_off, 5),
            // Notifications default to on, so the row reads "On" until toggled.
            "3 " + str(R.string.show_more_notify, str(R.string.common_on)),
            "4 " + str(R.string.show_more_skip_intro, str(R.string.common_off)),
            "5 " + str(R.string.show_more_skip_outro, str(R.string.common_off)),
            "6 " + str(R.string.show_more_mark_all_played),
            "7 " + str(R.string.action_unsubscribe),
            "8 " + str(R.string.action_open_website),
            "9 " + str(R.string.action_share_feed),
        ).forEach { composeRule.pressDownUntilRowDisplayed(it) }
    }

    @Test
    fun `toggling notify flips the label from On to Off`() {
        showScreen(seedShow())

        composeRule.onNodeWithText(
            "3 " + str(R.string.show_more_notify, str(R.string.common_on)),
        ).performClick()

        composeRule.waitUntilExactlyOneExists(
            hasText("3 " + str(R.string.show_more_notify, str(R.string.common_off))),
            timeoutMillis = 5_000,
        )
    }

    @Test
    fun `cycling skip intro shows a seconds label`() {
        showScreen(seedShow())

        composeRule.onNodeWithText(
            "4 " + str(R.string.show_more_skip_intro, str(R.string.common_off)),
        ).performClick()

        composeRule.waitUntilExactlyOneExists(
            hasText("4 " + str(R.string.show_more_skip_intro, str(R.string.show_more_skip_seconds, 15))),
            timeoutMillis = 5_000,
        )
    }

    @Test
    fun `unsubscribing asks first and confirms`() {
        val podcastId = seedShow()
        showScreen(podcastId)

        composeRule.onNodeWithText("7 " + str(R.string.action_unsubscribe)).performClick()
        composeRule.onNodeWithText(str(R.string.show_more_unsubscribe_message, SHOW_TITLE))
            .assertIsDisplayed()
        // The row and the dialog both read "Unsubscribe"; only the button is clickable.
        composeRule.onNode(
            hasText(str(R.string.action_unsubscribe)) and hasClickAction(),
        ).performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) { unsubscribed == 1 }
        // Unsubscribing is a soft delete, so the row is gone from the observed
        // list even though the podcast record is still in the table.
        runBlocking { assertNull(podcasts.observePodcast(podcastId).first()) }
    }

    @Test
    fun `cancelling the unsubscribe keeps the show`() {
        val podcastId = seedShow()
        showScreen(podcastId)

        composeRule.onNodeWithText("7 " + str(R.string.action_unsubscribe)).performClick()
        composeRule.onNodeWithText(str(R.string.common_cancel)).performClick()

        runBlocking { assertEquals(podcastId, podcasts.observePodcast(podcastId).first()?.id) }
        assertEquals(0, unsubscribed)
    }

    @Test
    fun `the hint bar is hidden on show options`() {
        showScreen(seedShow())

        composeRule.onNodeWithTag("hint-bar").assertDoesNotExist()
        composeRule.onNodeWithText(str(R.string.hint_close)).assertDoesNotExist()
    }

    @Test
    fun `refreshing calls the refresher for this show`() {
        val podcastId = seedShow()
        showScreen(podcastId)

        composeRule.onNodeWithText("1 " + str(R.string.show_more_refresh)).performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) { refresher.calls == 1 }
    }

    private companion object {
        const val SHOW_TITLE = "Deep Dive Show"
    }
}
