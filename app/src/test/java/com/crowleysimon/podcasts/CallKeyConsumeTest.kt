package com.crowleysimon.podcasts

import android.os.SystemClock
import android.view.KeyEvent
import android.view.Window
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.testing.PlaybackServiceRule
import com.crowleysimon.podcasts.testing.dispatchKey
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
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

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class CallKeyConsumeTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val playbackRule = PlaybackServiceRule()

    @get:Rule(order = 2)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var playbackConnection: PlaybackConnection

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var queue: QueueRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Before
    fun setUp() {
        hiltRule.inject()
        playbackRule.registerService()
        runBlocking {
            database.clearAllTables()
            val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = "e1",
                        podcastId = podcastId,
                        guid = "e1",
                        title = "Episode e1",
                        descriptionHtml = null,
                        link = null,
                        audioUrl = "https://example.com/e1.mp3",
                        audioLengthBytes = null,
                        audioMimeType = null,
                        durationSeconds = null,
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
            queue.enqueue("e1")
        }
    }

    @After
    fun tearDown() {
        playbackRule.releaseConnection(playbackConnection)
    }

    @Test
    fun callKeyIsConsumedWhileATextFieldHasFocus() {
        openAddByUrl()

        assertCallWasConsumed("Add by URL")
    }

    @Test
    fun callKeyRepeatsAreConsumedWhileATextFieldHasFocus() {
        openAddByUrl()

        val handled = mutableListOf<Pair<Int, Boolean>>()
        val activity = composeRule.activity
        val window = activity.window
        val original = window.callback
        window.callback = object : Window.Callback by original {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                val result = original.dispatchKeyEvent(event)
                handled += event.action to result
                return result
            }
        }

        val downTime = SystemClock.uptimeMillis()
        window.callback.dispatchKeyEvent(KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CALL, 0))
        window.callback.dispatchKeyEvent(KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CALL, 1))
        window.callback.dispatchKeyEvent(KeyEvent(downTime, downTime, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_CALL, 1))
        composeRule.waitForIdle()

        val downs = handled.filter { it.first == KeyEvent.ACTION_DOWN }
        assertEquals(2, downs.size)
        assertTrue(downs.all { it.second })
        assertCallWasConsumed("Add by URL")
    }

    @Test
    fun callKeyOnHomeIsConsumed() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)

        assertCallWasConsumed("Podcasts")
    }

    /**
     * Call at the activity boundary while a confirm dialog is showing.
     *
     * This does NOT exercise the dialog's own key handling. The dialog lives in
     * its own window, and `Activity.dispatchKeyEvent` only reaches the activity's
     * window, so the dialog's `onPreviewKeyEvent` never sees this press. What the
     * test can falsify is the boundary contract: the activity consumes Call with
     * the modal up. Whether the dialog stays up is not falsifiable here — nothing
     * in this test can reach the dialog's window to dismiss it. The dialog's own
     * swallow and the fall-through to the screen's global Call action behind the
     * modal are device-checklist items. The checklist lives at
     * `docs/testing/manual-device-checklist.md` (Keypad-only audit) and is
     * untracked by design (`docs/` is gitignored; see `family/SESSION-HANDOFF.md`
     * §5.2, "Other settled decisions").
     */
    @Test
    fun callKeyIsConsumedWithAConfirmDialogShowing() {
        openClearQueueDialog()

        assertCallWasConsumed("Remove every episode from the queue?")
    }

    private fun openAddByUrl() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }
        composeRule.waitUntilExactlyOneExists(hasText("5 Add by URL"), timeoutMillis = 5_000)
        repeat(4) { composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) } }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntilExactlyOneExists(hasText("URL: ", substring = true), timeoutMillis = 5_000)
    }

    private fun openClearQueueDialog() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }
        composeRule.waitUntilExactlyOneExists(hasText("2 Queue"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("2 Queue").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Clear queue"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Clear queue").performClick()
        composeRule.waitUntilExactlyOneExists(
            hasText("Remove every episode from the queue?"),
            timeoutMillis = 5_000,
        )
    }

    private fun assertCallWasConsumed(visibleText: String) {
        assertTrue("Call must be consumed on $visibleText", dispatchCall())
        composeRule.onNodeWithText(visibleText).assertIsDisplayed()
    }

    private fun dispatchCall(): Boolean {
        var consumed = false
        composeRule.runOnUiThread {
            consumed = composeRule.activity.dispatchKey(KeyEvent.KEYCODE_CALL)
        }
        composeRule.waitForIdle()
        return consumed
    }
}
