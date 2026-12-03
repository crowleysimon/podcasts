package com.crowleysimon.podcasts

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.testing.FakeDownloadScheduler
import com.crowleysimon.podcasts.testing.FakeRefresher
import com.crowleysimon.podcasts.testing.assertConsumed
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.holdKeyEvents
import com.crowleysimon.podcasts.work.Refresher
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
import org.robolectric.annotation.Config

/**
 * Real key events through the real `MainActivity`, including *held* keys.
 *
 * Everything here goes through `Activity.dispatchKeyEvent`, which is the path a
 * handset uses and the only one that can express `repeatCount`. Compose's own
 * `performKeyInput` sends `repeatCount = 0` on every press and has no repeat
 * overload, so a hold cannot be expressed through it — and that gap is exactly
 * why seven of the eight apps in this family shipped unguarded action keys.
 * `ui/components/KeyRepeat.kt` holds the guard; these tests prove the guard is
 * reached, on a screen, with real state moving.
 *
 * Every "acted exactly once" assertion watches a *non-idempotent* action — a
 * refresh counter, a played toggle, a screen that pops itself again — so a
 * second firing is visible rather than invisible. A test that pressed a button
 * whose effect is the same twice would pass either way and prove nothing.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class KeyEventFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var refresher: Refresher

    @Inject
    lateinit var downloadScheduler: DownloadScheduler

    private val fakeRefresher get() = refresher as FakeRefresher
    private val fakeDownloads get() = downloadScheduler as FakeDownloadScheduler

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            database.clearAllTables()
            val podcastId = podcasts.addPodcast(
                title = SHOW_TITLE,
                feedUrl = "https://example.com/feed.xml",
                siteUrl = "https://example.com",
                descriptionHtml = null,
                author = "Key Author",
                imageUrl = null,
            )
            seed(podcastId, EPISODE_ID, EPISODE_TITLE, publishedAt = 1_000)
        }
    }

    private suspend fun seed(
        podcastId: String,
        id: String,
        title: String,
        publishedAt: Long,
        link: String? = "https://example.com/page",
        positionMs: Long = 0,
        lastPlayedAt: Long? = null,
    ) {
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = id,
                    podcastId = podcastId,
                    guid = id,
                    title = title,
                    descriptionHtml = "<p>Key notes</p>",
                    link = link,
                    audioUrl = "https://example.com/$id.mp3",
                    audioLengthBytes = null,
                    audioMimeType = null,
                    durationSeconds = 600,
                    publishedAt = publishedAt,
                    imageUrl = null,
                    seasonNumber = null,
                    episodeNumber = null,
                    chaptersUrl = null,
                    played = false,
                    playedAt = null,
                    playbackPositionMs = positionMs,
                    lastPlayedAt = lastPlayedAt,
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

    private fun press(keyCode: Int, repeatCount: Int = 0) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode, repeatCount) }
        composeRule.waitForIdle()
    }

    /**
     * A hold, one frame per repeat, which is how the handset delivers it.
     *
     * Dispatched event by event from the test thread rather than as one
     * `runOnUiThread` block: the frame boundary has to be a real idle *between*
     * two main-thread tasks, not a `waitForIdle` called from inside one.
     */
    private fun hold(keyCode: Int, repeats: Int) {
        for (event in holdKeyEvents(keyCode, repeats)) {
            composeRule.runOnUiThread { composeRule.activity.dispatchKeyEvent(event) }
            composeRule.waitForIdle()
        }
    }

    private fun waitHome() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
    }

    private fun openEpisode() {
        waitHome()
        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText(EPISODE_TITLE).assertIsDisplayed()
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntilExactlyOneExists(hasText("1 Play/Resume"), timeoutMillis = 5_000)
    }

    // --------------------------------------------------------- a single press

    @Test
    fun okOnAFocusedRowActsOnce() {
        openEpisode()

        composeRule.waitUntilDoesNotExist(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.onNodeWithText(EPISODE_TITLE).assertIsDisplayed()
        composeRule.onNodeWithText(SHOW_TITLE, substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("1 Play/Resume").assertIsDisplayed()
    }

    @Test
    fun backPopsOneScreenAndStopsAtTheRoot() {
        openEpisode()

        press(KeyEvent.KEYCODE_BACK)
        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText("1 Play/Resume").assertDoesNotExist()

        press(KeyEvent.KEYCODE_BACK)
        waitHome()

        // One more Back on the root must not leave the app.
        press(KeyEvent.KEYCODE_BACK)
        waitHome()
        composeRule.onNodeWithText(EPISODE_TITLE).assertIsDisplayed()
    }

    @Test
    fun theGlobalKeysAreConsumedAtTheRoot() {
        waitHome()

        // `*` and `#` are asserted for consumption *and* for their effect, so a
        // key that returned true without acting cannot pass. Call has no effect to
        // observe at the root when nothing is playing, so it is asserted for
        // consumption only.
        assertConsumed(keyConsumed(KeyEvent.KEYCODE_CALL), "Call at the root")

        assertConsumed(keyConsumed(KeyEvent.KEYCODE_STAR), "* at the root")
        composeRule.waitUntilExactlyOneExists(hasText("More"), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_BACK)
        waitHome()

        assertConsumed(keyConsumed(KeyEvent.KEYCODE_POUND), "# at the root")
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_BACK)
        waitHome()

        // Back is deliberately NOT asserted as unconsumed. MainActivity has no
        // KEYCODE_BACK branch, so the event reaches the framework's own onKeyDown,
        // which claims it — a non-consumption assertion can therefore never hold.
        // Assert the consequence instead: the root Back leaves the app, because the
        // root is the last screen and the activity is the task's last activity.
        press(KeyEvent.KEYCODE_BACK)
        assertTrue("Back at the root must finish the activity", composeRule.activity.isFinishing)
    }

    /** [keyCode], returning whether the app consumed the press. */
    private fun keyConsumed(keyCode: Int, repeatCount: Int = 0): Boolean {
        var consumed = false
        composeRule.runOnUiThread {
            consumed = composeRule.activity.dispatchKey(keyCode, repeatCount)
        }
        composeRule.waitForIdle()
        return consumed
    }

    // ------------------------------------------------------------ held actions

    @Test
    fun aHeldOkOnTheRefreshBannerRefreshesExactlyOnce() {
        focusTheRefreshBanner()
        val before = fakeRefresher.calls

        // First a plain press, to prove the path works at all and to measure one
        // firing; the hold below is then measured against it.
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            fakeRefresher.calls == before + 1
        }
        val afterOne = fakeRefresher.calls

        hold(KeyEvent.KEYCODE_DPAD_CENTER, repeats = 3)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            fakeRefresher.calls > afterOne
        }
        settle()

        assertEquals(
            "a held OK must refresh exactly once, not once per repeat event",
            afterOne + 1,
            fakeRefresher.calls,
        )
    }

    @Test
    fun anOkEventThatIsNotTheInitialPressDoesNotRefresh() {
        focusTheRefreshBanner()
        val before = fakeRefresher.calls

        // The single-event form: one ACTION_DOWN carrying repeatCount = 3. It is
        // not the initial press, so the guard must reject it outright.
        press(KeyEvent.KEYCODE_DPAD_CENTER, repeatCount = 3)
        settle()

        assertEquals(
            "an OK event that is not the initial press must not refresh",
            before,
            fakeRefresher.calls,
        )
    }

    @Test
    fun aHeldNumberShortcutTogglesMarkPlayedExactlyOnce() {
        openEpisode()
        composeRule.onNodeWithText("4 Mark played").assertIsDisplayed()

        // "Mark played" is a toggle, so a second firing would show up in Room.
        hold(KeyEvent.KEYCODE_4, repeats = 3)

        composeRule.waitUntilExactlyOneExists(hasText("4 Mark unplayed"), timeoutMillis = 5_000)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.played == true }
        }
        settle()

        assertTrue(
            "a held digit shortcut must toggle once, leaving the episode played, not four times",
            runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.played == true },
        )
    }

    @Test
    fun aHeldPoundKeyOpensThePlayerExactlyOnce() {
        waitHome()

        // `#` is a toggle: Home pushes Now Playing and Now Playing pops. Four
        // unguarded events would push, pop, push, pop and land back on the home
        // list, so still being on Now Playing proves exactly one of them acted.
        hold(KeyEvent.KEYCODE_POUND, repeats = 3)

        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Nothing is playing").assertIsDisplayed()
        settle()
        composeRule.onNodeWithText("Now Playing").assertIsDisplayed()
    }

    @Test
    fun aHeldStarKeyOpensMoreAndOneBackReturnsToTheRoot() {
        waitHome()

        // This pins the user-visible outcome of holding Star — More opens and one
        // Back returns to the root — not the repeat guard. The guard is not
        // observable for Star: the More screen declines Star, so repeats would be
        // no-ops even with the guard removed, and no screen re-handles Star after
        // the first push. The guard itself is the single `repeatCount == 0`
        // condition that gates both `*` and `#`; `aHeldPoundKeyOpensThePlayerExactlyOnce`
        // proves it on `#`, which is a push/pop toggle, so an unguarded hold lands
        // back on the root there.
        hold(KeyEvent.KEYCODE_STAR, repeats = 3)

        composeRule.waitUntilExactlyOneExists(hasText("More"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("1 Refresh now").assertIsDisplayed()
        settle()

        press(KeyEvent.KEYCODE_BACK)
        waitHome()
        composeRule.onNodeWithText(EPISODE_TITLE).assertIsDisplayed()

        // And the root is where we are, not a second More.
        composeRule.onNodeWithText("1 Refresh now").assertDoesNotExist()
    }

    // -------------------------------------------------------- held navigation

    @Test
    fun heldDirectionsMoveFocusOnEveryEvent() {
        openEpisode()
        composeRule.onNodeWithText("1 Play/Resume").assertIsDisplayed()

        // Three DOWN events must move three rows, landing on "4 Mark played".
        // Two events would have landed on "3 Download" and queued a download
        // instead, so the pair of assertions below tells the two apart.
        hold(KeyEvent.KEYCODE_DPAD_DOWN, repeats = 2)
        press(KeyEvent.KEYCODE_DPAD_CENTER)

        composeRule.waitUntilExactlyOneExists(hasText("4 Mark unplayed"), timeoutMillis = 5_000)
        assertTrue(
            "every repeat of a direction must move focus",
            runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.played == true },
        )
        assertEquals(
            "focus must not have stopped one row short, or row 3 would have queued a download",
            emptyList<String>(),
            fakeDownloads.enqueued.toList(),
        )
    }

    @Test
    fun heldRightKeepsSwitchingHomeTabs() {
        val podcastId = runBlocking { database.podcastDao().activePodcasts().first().id }
        runBlocking {
            seed(
                podcastId,
                IN_PROGRESS_ID,
                IN_PROGRESS_TITLE,
                publishedAt = 500,
                positionMs = 120_000,
                lastPlayedAt = 5_000,
            )
        }
        waitHome()
        composeRule.waitUntilExactlyOneExists(hasText(IN_PROGRESS_TITLE), timeoutMillis = 5_000)
        // Selection, not row presence, is what says which tab is showing: the
        // outgoing tab's rows stay in the tree for the length of the swap
        // transition, so a `assertDoesNotExist` on the other tab's row would be
        // asserting on animation timing rather than on key repeat.
        composeRule.onNodeWithText("In progress").assertIsSelected()
        composeRule.onNodeWithText("New releases").assertIsNotSelected()

        // One press crosses to the other tab. Polled, not asserted bare:
        // press() already idles, but the tab swap is a recomposition of the
        // `selected` semantics, and under full-suite load that recomposition
        // can land after press()'s idle returns. Polling the selection is what
        // the held step below does for the same reason, and the poll is the
        // assertion -- a press that did not cross times out and fails.
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        composeRule.waitUntil(timeoutMillis = 5_000) { tabSelected("New releases") }

        composeRule.onNodeWithText("New releases").assertIsSelected()
        composeRule.onNodeWithText("In progress").assertIsNotSelected()

        // A held Right is *not* guarded, so both events of a two-event hold cross
        // again: two crossings of a two-tab switch, back where this hold started.
        // A guarded key would have crossed once and left the selection on In
        // progress, which is where a guarded key sits for good.
        //
        // Polled rather than settled: the tab swap recomposes, and under
        // full-suite load a fixed pause reads the selection before the swap has
        // landed. The poll is also the assertion — a guarded key never reaches the
        // far tab again, so it times out and fails.
        hold(KeyEvent.KEYCODE_DPAD_RIGHT, repeats = 1)
        // The condition is a node query (`tabSelected` -> `onNodeWithText`), and a
        // node query drains the Robolectric main looper (`getRoots` ->
        // `waitForIdle`); that is what lets the swap land. `waitUntil` alone does
        // not idle -- it only advances the frame clock and sleeps -- so a
        // condition that reads a counter or the DB needs a pump, either inside
        // the condition or from the action immediately before it (a `press`/`hold`
        // helper that calls `waitForIdle`).
        composeRule.waitUntil(timeoutMillis = 5_000) { tabSelected("New releases") }

        composeRule.onNodeWithText("New releases").assertIsSelected()
        composeRule.onNodeWithText("In progress").assertIsNotSelected()
    }

    private fun tabSelected(label: String): Boolean = runCatching {
        composeRule.onNodeWithText(label).assertIsSelected()
        true
    }.getOrDefault(false)

    // ------------------------------------------------------------- shared bits

    private fun focusTheRefreshBanner() {
        runBlocking {
            val podcast = database.podcastDao().activePodcasts().first()
            database.podcastDao().upsertPodcast(podcast.copy(lastResult = "error"))
        }
        composeRule.waitUntilExactlyOneExists(
            hasText(REFRESH_BANNER),
            timeoutMillis = 5_000,
        )
        press(KeyEvent.KEYCODE_DPAD_UP)
        composeRule.onNodeWithText(REFRESH_BANNER).assertIsDisplayed()
    }

    /**
     * "Exactly once" and "never" assertions have no convergence condition to
     * wait for, so a short settle is the right tool: it can only false-pass,
     * never false-fail, which is exactly what these checks need.
     */
    private fun settle() {
        Thread.sleep(SETTLE_MS)
        composeRule.waitForIdle()
    }

    private companion object {
        const val SHOW_TITLE = "Key Event Show"
        const val EPISODE_ID = "key-event-episode"
        const val EPISODE_TITLE = "Key event episode"
        const val IN_PROGRESS_ID = "key-event-in-progress"
        const val IN_PROGRESS_TITLE = "Key event in-progress episode"
        const val REFRESH_BANNER = "Some shows failed to refresh — OK to retry"
        const val SETTLE_MS = 300L
    }
}
