package com.crowleysimon.podcasts.ui.screens.nowplaying

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import com.crowleysimon.podcasts.testing.robots.NowPlayingEmptyStateLayoutRobot

/**
 * NowPlayingEmptyState has no non-obvious shortcuts, so its HintBar hides its
 * dock while keeping the weighted Spacer and bottom nav-bar inset intact.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class NowPlayingEmptyStateLayoutTest {
    @get:Rule
    val robot = NowPlayingEmptyStateLayoutRobot()

    @Test
    fun emptyStateHidesTheHintBar() {
        robot.setContent { NowPlayingEmptyState(onBack = {}) }
        robot.waitForIdle()

        robot.assertTextDisplayed("Nothing is playing")
        robot.assertTagAbsent("hint-bar")
        robot.assertTextAbsent("Back", substring = true)
    }
}
