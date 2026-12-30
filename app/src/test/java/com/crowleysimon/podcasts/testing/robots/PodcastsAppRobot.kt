package com.crowleysimon.podcasts.testing.robots

import android.view.KeyEvent
import androidx.annotation.StringRes
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.crowleysimon.podcasts.MainActivity
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.holdKeyEvents
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/**
 * Thin Layer 4 test driver for [MainActivity] flows.
 *
 * Exposes hardware-key dispatch, idle/await helpers, and per-screen domain robots.
 * Tests may still access [composeRule] directly for one-off assertions or checks.
 */
@OptIn(ExperimentalTestApi::class)
class PodcastsAppRobot : TestRule {
    val composeRule: AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity> =
        createAndroidComposeRule<MainActivity>()

    val home = HomeRobot(this)
    val moreMenu = MoreMenuRobot(this)
    val nowPlaying = NowPlayingRobot(this)
    val queue = QueueRobot(this)
    val show = ShowRobot(this)
    val episode = EpisodeRobot(this)
    val downloads = DownloadsRobot(this)
    val search = SearchRobot(this)
    val settings = SettingsRobot(this)

    override fun apply(base: Statement, description: Description): Statement =
        composeRule.apply(base, description)

    /** Dispatches a single hardware key through [MainActivity.dispatchKeyEvent]. */
    fun pressKey(keyCode: Int, repeatCount: Int = 0): Boolean {
        var consumed = false
        composeRule.runOnUiThread {
            consumed = composeRule.activity.dispatchKey(keyCode, repeatCount)
        }
        return consumed
    }

    /**
     * Dispatches a held-key stream (rising repeat counts, then ACTION_UP), pumping
     * Compose idle between events so each repeat sees recomposed state.
     */
    fun holdKey(keyCode: Int, repeats: Int = 3) {
        for (event in holdKeyEvents(keyCode, repeats)) {
            composeRule.runOnUiThread { composeRule.activity.dispatchKeyEvent(event) }
            composeRule.waitForIdle()
        }
    }

    fun back(): Boolean = pressKey(KeyEvent.KEYCODE_BACK)

    fun dpadDown() {
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
    }

    fun dpadUp() {
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
    }

    fun dpadLeft() {
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
    }

    fun dpadRight() {
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
    }

    fun dpadCenter() {
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    }

    fun openMore() {
        pressKey(KeyEvent.KEYCODE_STAR)
        moreMenu.awaitShown()
    }

    fun openNowPlaying() {
        pressKey(KeyEvent.KEYCODE_POUND)
        nowPlaying.awaitShown()
    }

    fun waitForIdle() = composeRule.waitForIdle()

    fun await(timeoutMillis: Long = DEFAULT_TIMEOUT_MS, condition: () -> Boolean) {
        composeRule.waitUntil(timeoutMillis = timeoutMillis, condition = condition)
    }

    fun runOnActivity(action: MainActivity.() -> Unit) {
        composeRule.runOnUiThread { composeRule.activity.action() }
    }

    fun string(@StringRes id: Int, vararg args: Any): String =
        composeRule.activity.getString(id, *args)

    companion object {
        internal const val DEFAULT_TIMEOUT_MS = 5_000L
    }
}
