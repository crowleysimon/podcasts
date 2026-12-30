package com.crowleysimon.podcasts.testing.robots

import android.view.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.podcasts.R

@OptIn(ExperimentalTestApi::class)
class QueueRobot(private val app: PodcastsAppRobot) {
    fun awaitShown(timeoutMillis: Long = PodcastsAppRobot.DEFAULT_TIMEOUT_MS) {
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.title_queue)),
            timeoutMillis = timeoutMillis,
        )
    }

    fun awaitEmpty(timeoutMillis: Long = PodcastsAppRobot.DEFAULT_TIMEOUT_MS) {
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.queue_empty)),
            timeoutMillis = timeoutMillis,
        )
    }

    fun openOptions() {
        app.pressKey(KeyEvent.KEYCODE_STAR)
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.title_queue_options)),
            timeoutMillis = PodcastsAppRobot.DEFAULT_TIMEOUT_MS,
        )
    }

    fun requestClearQueue() {
        val label = app.string(R.string.queue_clear)
        app.composeRule.waitUntilExactlyOneExists(
            hasText(label),
            timeoutMillis = PodcastsAppRobot.DEFAULT_TIMEOUT_MS,
        )
        app.composeRule.onNodeWithText(label).performClick()
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.queue_clear_message)),
            timeoutMillis = PodcastsAppRobot.DEFAULT_TIMEOUT_MS,
        )
    }

    fun confirmClear() {
        app.composeRule.onNodeWithText(app.string(R.string.queue_clear_confirm)).performClick()
    }
}
