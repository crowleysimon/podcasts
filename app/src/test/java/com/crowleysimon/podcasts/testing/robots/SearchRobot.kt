package com.crowleysimon.podcasts.testing.robots

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import com.crowleysimon.podcasts.R

@OptIn(ExperimentalTestApi::class)
class SearchRobot(private val app: PodcastsAppRobot) {
    fun awaitShown(timeoutMillis: Long = PodcastsAppRobot.DEFAULT_TIMEOUT_MS) {
        app.composeRule.waitUntilExactlyOneExists(
            hasText(app.string(R.string.search_field_prefix), substring = true),
            timeoutMillis = timeoutMillis,
        )
    }

    fun typeQuery(query: String) {
        app.composeRule.onNode(hasSetTextAction()).performTextInput(query)
    }

    fun submit() {
        app.composeRule.onNode(hasSetTextAction()).performImeAction()
    }

    fun searchFor(query: String) {
        typeQuery(query)
        submit()
    }
}
