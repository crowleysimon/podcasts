package com.crowleysimon.podcasts.testing.robots

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.podcasts.R

@OptIn(ExperimentalTestApi::class)
class EpisodeRobot(private val app: PodcastsAppRobot) {
    fun awaitShown(timeoutMillis: Long = PodcastsAppRobot.DEFAULT_TIMEOUT_MS) {
        app.composeRule.waitUntilExactlyOneExists(
            hasText("1 ${app.string(R.string.episode_action_play)}"),
            timeoutMillis = timeoutMillis,
        )
    }

    fun openFromList(episodeTitle: String) {
        app.composeRule.onNodeWithText(episodeTitle, substring = true).performClick()
        awaitShown()
    }

    fun playOrResume() {
        app.composeRule.onNodeWithText("1 ${app.string(R.string.episode_action_play)}").performClick()
    }

    fun requestDeleteDownload() {
        val label = "3 ${app.string(R.string.episode_download_delete)}"
        app.composeRule.waitUntilExactlyOneExists(
            hasText(label),
            timeoutMillis = PodcastsAppRobot.DEFAULT_TIMEOUT_MS,
        )
        app.composeRule.onNodeWithText(label).performClick()
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.episode_download_delete_message)),
            timeoutMillis = PodcastsAppRobot.DEFAULT_TIMEOUT_MS,
        )
    }

    fun confirmDeleteDownload() {
        app.composeRule.onNodeWithText(app.string(R.string.episode_download_delete_confirm)).performClick()
    }
}
