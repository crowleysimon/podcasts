package com.crowleysimon.podcasts.testing.robots

import android.view.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import com.crowleysimon.podcasts.R

@OptIn(ExperimentalTestApi::class)
class DownloadsRobot(private val app: PodcastsAppRobot) {
    fun awaitShown(timeoutMillis: Long = PodcastsAppRobot.DEFAULT_TIMEOUT_MS) {
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.title_downloads)),
            timeoutMillis = timeoutMillis,
        )
    }

    fun openOptions() {
        app.pressKey(KeyEvent.KEYCODE_STAR)
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.title_downloads_options)),
            timeoutMillis = PodcastsAppRobot.DEFAULT_TIMEOUT_MS,
        )
    }
}
