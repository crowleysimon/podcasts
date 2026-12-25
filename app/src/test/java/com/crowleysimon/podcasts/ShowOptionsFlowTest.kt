package com.crowleysimon.podcasts

import android.content.Context
import android.content.Intent
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.holdKeyEvents
import com.crowleysimon.podcasts.testing.nextStartedIntent
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.crowleysimon.podcasts.testing.robots.ShowOptionsFlowRobot

/**
 * Per-show options (`ShowMoreScreen`) driven through the real Hilt graph, real
 * Room database, and real hardware key path:
 * - Auto-download, skip-intro, and skip-outro cycling via number shortcuts
 *   persisting in Room and updating the rendered labels.
 * - Held-key repeat guard on number shortcuts (`holdKeyEvents` toggles Notify
 *   once rather than once per repeat).
 * - Unsubscribe confirmation dialog: dismissing via Back leaves the show
 *   intact; confirming deletes it from Room and unwinds two levels back to
 *   Subscriptions.
 * - Open website (`8`) and Share feed URL (`9`) dispatch the expected system
 *   intents.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class ShowOptionsFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val robot = ShowOptionsFlowRobot()

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var database: PodcastsDatabase

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private var podcastId: String = ""

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            database.clearAllTables()
            podcastId = podcasts.addPodcast(
                title = SHOW_TITLE,
                feedUrl = FEED_URL,
                siteUrl = SITE_URL,
                descriptionHtml = null,
                author = "Host",
                imageUrl = null,
            )
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = EPISODE_ID,
                        podcastId = podcastId,
                        guid = EPISODE_ID,
                        title = EPISODE_TITLE,
                        descriptionHtml = null,
                        link = null,
                        audioUrl = "https://example.com/ep1.mp3",
                        audioLengthBytes = null,
                        audioMimeType = "audio/mpeg",
                        durationSeconds = 600,
                        publishedAt = 1_000L,
                        imageUrl = null,
                        seasonNumber = null,
                        episodeNumber = null,
                        chaptersUrl = null,
                        played = false,
                        playedAt = null,
                        playbackPositionMs = 0L,
                        lastPlayedAt = null,
                        speedOverride = null,
                        downloadState = DownloadState.NONE.name,
                        downloadPath = null,
                        downloadedBytes = 0L,
                        downloadTotalBytes = null,
                        downloadError = null,
                        firstSeenAt = 1_000L,
                        updatedAt = 1_000L,
                    ),
                ),
            )
        }
    }

    private fun press(keyCode: Int) {
        robot.runOnActivity { dispatchKey(keyCode) }
        robot.waitForIdle()
    }

    private fun pressBack() {
        robot.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        robot.waitForIdle()
    }

    private fun hold(keyCode: Int, repeats: Int = 3) {
        for (event in holdKeyEvents(keyCode, repeats)) {
            robot.runOnActivity { dispatchKeyEvent(event) }
            robot.waitForIdle()
        }
    }

    private fun openShowOptions() {
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_STAR)
        robot.awaitExactText("3 Subscriptions", timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_3)
        robot.awaitExactText(SHOW_TITLE, timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.awaitExactText("Filter: All", timeoutMillis = 5_000)
        robot.awaitExactText(EPISODE_TITLE, timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_STAR)
        robot.awaitExactText("Show options", timeoutMillis = 5_000)
        robot.awaitExactText("1 Refresh this show", timeoutMillis = 5_000)
    }

    @Test
    fun numberShortcutsCycleAutoDownloadAndSkipIntervalsInRoom() {
        openShowOptions()

        // 2 cycles Auto-download: default count is 3, so Off -> On (newest 5) -> Off -> On (newest 10).
        robot.awaitExactText("2 Auto-download: Off — OK for newest 5", timeoutMillis = 5_000,)
        press(KeyEvent.KEYCODE_2)
        robot.awaitExactText("2 Auto-download: newest 5 — OK for off", timeoutMillis = 5_000,)
        val afterFirstToggle = runBlocking { podcasts.getPodcast(podcastId) }!!
        assertTrue("autoDownload must be enabled", afterFirstToggle.autoDownload)
        assertEquals(5, afterFirstToggle.autoDownloadCount)

        press(KeyEvent.KEYCODE_2)
        robot.awaitExactText("2 Auto-download: Off — OK for newest 10", timeoutMillis = 5_000,)
        assertFalse("autoDownload must turn off on second press", runBlocking { podcasts.getPodcast(podcastId) }!!.autoDownload)

        press(KeyEvent.KEYCODE_2)
        robot.awaitExactText("2 Auto-download: newest 10 — OK for off", timeoutMillis = 5_000,)
        val afterThirdToggle = runBlocking { podcasts.getPodcast(podcastId) }!!
        assertTrue("autoDownload must re-enable", afterThirdToggle.autoDownload)
        assertEquals(10, afterThirdToggle.autoDownloadCount)

        // 4 cycles Skip intro: Off -> 15 s -> 30 s.
        robot.awaitExactText("4 Skip intro: Off", timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_4)
        robot.awaitExactText("4 Skip intro: 15 s", timeoutMillis = 5_000)
        assertEquals(15_000L, runBlocking { podcasts.getPodcast(podcastId) }!!.skipFirstMs)

        press(KeyEvent.KEYCODE_4)
        robot.awaitExactText("4 Skip intro: 30 s", timeoutMillis = 5_000)
        assertEquals(30_000L, runBlocking { podcasts.getPodcast(podcastId) }!!.skipFirstMs)

        // 5 cycles Skip outro: Off -> 15 s.
        robot.awaitExactText("5 Skip outro: Off", timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_5)
        robot.awaitExactText("5 Skip outro: 15 s", timeoutMillis = 5_000)
        assertEquals(15_000L, runBlocking { podcasts.getPodcast(podcastId) }!!.skipLastMs)

        // Held 3 (Notify) must toggle exactly once across a 4-event hold stream.
        val notifyBefore = runBlocking { podcasts.getPodcast(podcastId) }!!.notifyNewEpisodes
        hold(KeyEvent.KEYCODE_3, repeats = 3)
        val expectedNotify = !notifyBefore
        robot.waitUntil(timeoutMillis = 5_000) {
            robot.waitForIdle()
            runBlocking { podcasts.getPodcast(podcastId)?.notifyNewEpisodes == expectedNotify }
        }
        assertEquals(expectedNotify, runBlocking { podcasts.getPodcast(podcastId) }!!.notifyNewEpisodes)
    }

    @Test
    fun unsubscribeCancelKeepsShowAndConfirmDeletesAndUnwindsToSubscriptions() {
        openShowOptions()

        val message = context.getString(R.string.show_more_unsubscribe_message, SHOW_TITLE)
        press(KeyEvent.KEYCODE_7)
        robot.awaitExactText(message, timeoutMillis = 5_000)
        assertNotNull("opening dialog must not delete the show", runBlocking { podcasts.getPodcast(podcastId) })

        // Cancel dismisses the confirmation dialog without deleting the show.
        robot.clickDialogText(context.getString(R.string.common_cancel))
        robot.awaitAbsentText(message, timeoutMillis = 5_000)
        robot.awaitExactText("Show options", timeoutMillis = 5_000)
        assertNotNull("cancelling dialog must keep the show", runBlocking { podcasts.getPodcast(podcastId) })

        // Re-open Unsubscribe and confirm: deletes the show and pops both
        // ShowMore and Show, landing back on Subscriptions.
        press(KeyEvent.KEYCODE_7)
        robot.awaitExactText(message, timeoutMillis = 5_000)
        robot.clickTag("confirm-action")
        robot.waitUntil(timeoutMillis = 5_000) {
            robot.waitForIdle()
            runBlocking { podcasts.activePodcasts().isEmpty() }
        }
        assertTrue("confirmed unsubscribe must remove the show from active podcasts", runBlocking { podcasts.activePodcasts().isEmpty() })
        assertNotNull("confirmed unsubscribe must mark deletedAt", runBlocking { podcasts.getPodcast(podcastId)?.deletedAt })
        robot.awaitExactText(context.getString(R.string.title_subscriptions), timeoutMillis = 5_000,)
        robot.awaitExactText(context.getString(R.string.empty_no_podcasts), timeoutMillis = 5_000,)
    }

    @Test
    fun openWebsiteAndShareFeedDispatchExternalIntents() {
        openShowOptions()

        press(KeyEvent.KEYCODE_8)
        val viewIntent = robot.nextStartedIntent()
        assertNotNull("8 Open website must start a VIEW intent", viewIntent)
        assertEquals(Intent.ACTION_VIEW, viewIntent!!.action)
        assertEquals(SITE_URL, viewIntent.data.toString())

        press(KeyEvent.KEYCODE_9)
        val chooserIntent = robot.nextStartedIntent()
        assertNotNull("9 Share feed URL must start a chooser intent", chooserIntent)
        assertEquals(Intent.ACTION_CHOOSER, chooserIntent!!.action)
        @Suppress("DEPRECATION")
        val target = chooserIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertNotNull("chooser must wrap an ACTION_SEND intent", target)
        assertEquals(Intent.ACTION_SEND, target!!.action)
        assertEquals(FEED_URL, target.getStringExtra(Intent.EXTRA_TEXT))

        // Back unwinds ShowMore -> Show -> Subscriptions.
        pressBack()
        robot.awaitExactText("Filter: All", timeoutMillis = 5_000)
        pressBack()
        robot.awaitExactText(context.getString(R.string.title_subscriptions), timeoutMillis = 5_000,)
    }

    private companion object {
        const val SHOW_TITLE = "Field Notes"
        const val FEED_URL = "https://example.com/field-notes.xml"
        const val SITE_URL = "https://example.com/field-notes"
        const val EPISODE_ID = "ep-field-1"
        const val EPISODE_TITLE = "Episode One"
    }
}
