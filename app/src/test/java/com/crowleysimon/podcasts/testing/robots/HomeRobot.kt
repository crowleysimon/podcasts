package com.crowleysimon.podcasts.testing.robots

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import com.crowleysimon.podcasts.R

@OptIn(ExperimentalTestApi::class)
class HomeRobot(private val app: PodcastsAppRobot) {
    fun awaitLoaded(timeoutMillis: Long = PodcastsAppRobot.DEFAULT_TIMEOUT_MS) {
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.title_home)),
            timeoutMillis = timeoutMillis,
        )
    }

    fun awaitGone(timeoutMillis: Long = PodcastsAppRobot.DEFAULT_TIMEOUT_MS) {
        app.composeRule.waitUntilDoesNotExist(
            hasText(app.string(R.string.title_home)),
            timeoutMillis = timeoutMillis,
        )
    }

    fun openNewReleasesTab() {
        awaitLoaded()
        app.dpadRight()
    }

    fun openInProgressTab() {
        awaitLoaded()
        app.dpadLeft()
    }

    fun openFocusedEpisode() {
        app.dpadCenter()
        app.episode.awaitShown()
    }
}
