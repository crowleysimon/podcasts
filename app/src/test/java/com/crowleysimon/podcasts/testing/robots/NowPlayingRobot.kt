package com.crowleysimon.podcasts.testing.robots

import android.view.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.podcasts.R

@OptIn(ExperimentalTestApi::class)
class NowPlayingRobot(private val app: PodcastsAppRobot) {
    fun awaitShown(timeoutMillis: Long = PodcastsAppRobot.DEFAULT_TIMEOUT_MS) {
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.title_now_playing)),
            timeoutMillis = timeoutMillis,
        )
    }

    fun awaitEmpty(timeoutMillis: Long = PodcastsAppRobot.DEFAULT_TIMEOUT_MS) {
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.np_nothing_playing)),
            timeoutMillis = timeoutMillis,
        )
        app.composeRule.onNodeWithText(app.string(R.string.np_nothing_playing)).assertIsDisplayed()
    }

    fun openOptions() {
        app.pressKey(KeyEvent.KEYCODE_STAR)
        app.composeRule.waitUntilExactlyOneExists(
            hasText("1 ${app.string(R.string.episode_action_mark_played)}"),
            timeoutMillis = PodcastsAppRobot.DEFAULT_TIMEOUT_MS,
        )
    }

    fun openSpeedPicker() {
        app.composeRule.onNodeWithText(app.string(R.string.np_speed), substring = true).performClick()
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.title_playback_speed)),
            timeoutMillis = PodcastsAppRobot.DEFAULT_TIMEOUT_MS,
        )
    }

    fun openSleepPicker() {
        app.composeRule.onNodeWithText(app.string(R.string.np_sleep), substring = true).performClick()
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.title_sleep_timer)),
            timeoutMillis = PodcastsAppRobot.DEFAULT_TIMEOUT_MS,
        )
    }

    fun close() {
        app.pressKey(KeyEvent.KEYCODE_POUND)
    }
}
