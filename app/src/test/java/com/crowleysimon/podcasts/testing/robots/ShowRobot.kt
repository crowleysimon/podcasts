package com.crowleysimon.podcasts.testing.robots

import android.view.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.podcasts.R

@OptIn(ExperimentalTestApi::class)
class ShowRobot(private val app: PodcastsAppRobot) {
    fun awaitShown(timeoutMillis: Long = PodcastsAppRobot.DEFAULT_TIMEOUT_MS) {
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.show_filter_label, app.string(R.string.show_filter_all))),
            timeoutMillis = timeoutMillis,
        )
    }

    fun openFromSubscriptions(showTitle: String) {
        app.moreMenu.openSubscriptions()
        app.composeRule.waitUntilExactlyOneExists(
            hasText(showTitle),
            timeoutMillis = PodcastsAppRobot.DEFAULT_TIMEOUT_MS,
        )
        app.composeRule.onNodeWithText(showTitle).performClick()
        awaitShown()
    }

    fun openOptions() {
        app.pressKey(KeyEvent.KEYCODE_STAR)
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.title_show_options)),
            timeoutMillis = PodcastsAppRobot.DEFAULT_TIMEOUT_MS,
        )
    }

    fun openOptionsFromSubscriptions(showTitle: String) {
        openFromSubscriptions(showTitle)
        openOptions()
    }
}
