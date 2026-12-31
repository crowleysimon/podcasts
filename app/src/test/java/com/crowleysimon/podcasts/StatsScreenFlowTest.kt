package com.crowleysimon.podcasts

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import com.crowleysimon.podcasts.data.ListeningSessionEntity
import com.crowleysimon.podcasts.data.ListeningStatsRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.testing.robots.PodcastsAppRobot
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Stats' own keypad path, through the real activity and real key events: a
 * recorded session puts the list on screen, the keys reach the focused node
 * (Down moves the highlight off the first row, Up brings it back, proven
 * through the `Selected` semantics the rows publish), OK activates nothing on
 * the read-only list, `#` — the app's secondary global key — opens the player
 * and closes it again, and Back returns to Settings.
 *
 * `*` inertness on Stats (GK-13) and the Settings route that reaches the
 * screen are covered by `GlobalKeyScreensFlowTest`; this is the focused-node
 * path the screen's DpadList/FocusableRow pair exists for, plus the global
 * `#` toggle the README promises on every screen.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class StatsScreenFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val app = PodcastsAppRobot()

    private val composeRule get() = app.composeRule

    @Inject
    lateinit var stats: ListeningStatsRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            database.clearAllTables()
            stats.record(
                ListeningSessionEntity(
                    id = "stats-flow-session",
                    episodeId = "e1",
                    podcastId = "p1",
                    podcastTitle = "Show",
                    startedAt = 1_000,
                    endedAt = 2_000,
                    wallMs = 3_600_000,
                    contentMs = 4_680_000,
                    silenceMs = 300_000,
                    speed = 1f,
                    seekForwardMs = 0,
                    seekBackMs = 0,
                    introSkippedMs = 0,
                    outroSkippedMs = 0,
                    completed = true,
                ),
            )
        }
    }

    private fun press(keyCode: Int) {
        app.pressKey(keyCode)
        app.waitForIdle()
    }

    private fun openStats() {
        app.home.awaitLoaded()
        app.moreMenu.openSettingsByKey()

        // Up wraps from Theme to Version, then Licences, then Stats; OK opens it.
        repeat(3) { app.dpadUp() }
        app.dpadCenter()
        composeRule.waitUntilExactlyOneExists(hasText("Time listened"), timeoutMillis = 5_000)
    }

    /**
     * Waits for and asserts *which* row is highlighted, through the `Selected`
     * semantics `FocusableRow` publishes for `index == selectedIndex &&
     * hasFocus`. Rows are not themselves focusable — the DpadList box is — so
     * this is the only observable that says where the focus highlight is. The
     * poll absorbs the list's late appearance and the focus request's frame.
     */
    private fun assertRowSelected(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(
                isSelected() and hasAnyDescendant(hasText(text)),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText(text)),
            useUnmergedTree = true,
        ).assertIsSelected()
    }

    @Test
    fun statsKeysMoveTheHighlightAndPoundTogglesThePlayer() {
        openStats()

        // The list owns focus on entry: Down moves the highlight and Up brings it back.
        assertRowSelected("Time listened")
        app.dpadDown()
        app.waitForIdle()
        assertRowSelected("Time saved")
        app.dpadUp()
        app.waitForIdle()
        assertRowSelected("Time listened")

        // The read-only recipe: OK activates nothing and must not leave the screen.
        app.dpadCenter()
        app.waitForIdle()
        assertRowSelected("Time listened")

        // `#` is the app's secondary global key: it opens the player from Stats
        // and a second `#` closes it again, landing back on Stats.
        app.openNowPlaying()
        app.nowPlaying.close()
        app.waitForIdle()
        composeRule.waitUntilExactlyOneExists(hasText("Time listened"), timeoutMillis = 5_000)

        // Back goes up one screen, to Settings. Settings restores the tail
        // position it had when Stats was opened, so the wait must target a
        // visible tail row rather than the off-screen Theme row.
        app.back()
        app.waitForIdle()
        composeRule.waitUntilExactlyOneExists(hasText("Open source licences"), timeoutMillis = 5_000)
    }
}
