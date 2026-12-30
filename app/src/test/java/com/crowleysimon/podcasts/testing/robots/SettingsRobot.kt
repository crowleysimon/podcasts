package com.crowleysimon.podcasts.testing.robots

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.testing.pressDownUntilRowDisplayed

@OptIn(ExperimentalTestApi::class)
class SettingsRobot(private val app: PodcastsAppRobot) {
    fun awaitShown(timeoutMillis: Long = PodcastsAppRobot.DEFAULT_TIMEOUT_MS) {
        app.composeRule.waitUntilExactlyOneExists(
            hasText("Theme: ", substring = true),
            timeoutMillis = timeoutMillis,
        )
    }

    fun scrollToExportLogs(maxPresses: Int = 30) {
        app.composeRule.pressDownUntilRowDisplayed(app.string(R.string.settings_export_logs), maxPresses = maxPresses)
    }

    fun openStats() {
        app.composeRule.pressDownUntilRowDisplayed(app.string(R.string.title_stats))
        app.dpadCenter()
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.title_stats)),
            timeoutMillis = PodcastsAppRobot.DEFAULT_TIMEOUT_MS,
        )
    }

    fun openLicences() {
        app.composeRule.pressDownUntilRowDisplayed(app.string(R.string.title_licences))
        app.dpadCenter()
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.title_licences)),
            timeoutMillis = PodcastsAppRobot.DEFAULT_TIMEOUT_MS,
        )
    }
}
