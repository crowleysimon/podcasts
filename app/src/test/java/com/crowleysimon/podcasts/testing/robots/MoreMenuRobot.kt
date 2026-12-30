package com.crowleysimon.podcasts.testing.robots

import android.view.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.podcasts.R

@OptIn(ExperimentalTestApi::class)
class MoreMenuRobot(private val app: PodcastsAppRobot) {
    fun awaitShown(timeoutMillis: Long = PodcastsAppRobot.DEFAULT_TIMEOUT_MS) {
        app.composeRule.waitUntilExactlyOneExists(
            hasText("1 ${app.string(R.string.more_refresh_now)}"),
            timeoutMillis = timeoutMillis,
        )
    }

    fun openQueue() {
        app.openMore()
        clickNumberedRow(2, app.string(R.string.title_queue))
        app.queue.awaitShown()
    }

    fun openSubscriptions() {
        app.openMore()
        clickNumberedRow(3, app.string(R.string.title_subscriptions))
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.title_subscriptions)),
            timeoutMillis = PodcastsAppRobot.DEFAULT_TIMEOUT_MS,
        )
    }

    fun openDownloads() {
        app.openMore()
        clickNumberedRow(4, app.string(R.string.title_downloads))
        app.downloads.awaitShown()
    }

    fun openAddByUrl() {
        app.openMore()
        clickNumberedRow(5, app.string(R.string.more_add_by_url))
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.addurl_field_prefix), substring = true),
            timeoutMillis = PodcastsAppRobot.DEFAULT_TIMEOUT_MS,
        )
    }

    fun openSettings() {
        app.openMore()
        clickNumberedRow(8, app.string(R.string.title_settings))
        app.settings.awaitShown()
    }

    fun openSettingsByKey() {
        app.openMore()
        app.pressKey(KeyEvent.KEYCODE_8)
        app.settings.awaitShown()
    }

    fun openSearch() {
        app.openMore()
        clickNumberedRow(9, app.string(R.string.title_search))
        app.search.awaitShown()
    }

    fun triggerRefreshNow() {
        app.openMore()
        clickNumberedRow(1, app.string(R.string.more_refresh_now))
    }

    fun openRow(number: Int, label: String) {
        app.openMore()
        clickNumberedRow(number, label)
    }

    private fun clickNumberedRow(number: Int, label: String) {
        val row = "$number $label"
        app.composeRule.waitUntilExactlyOneExists(
            hasText(row),
            timeoutMillis = PodcastsAppRobot.DEFAULT_TIMEOUT_MS,
        )
        app.composeRule.onNodeWithText(row).performClick()
    }
}
