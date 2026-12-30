package com.crowleysimon.podcasts.testing

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey

/**
 * Every screen in this app lists its rows in a LazyColumn, so a row below the
 * fold is not in the semantics tree at all until it is scrolled into view. The
 * lists are dpad lists, so the way a user reaches those rows is Down: press it
 * until the row is on screen, exactly as the remote would, then assert it.
 */
fun ComposeContentTestRule.pressDownUntilRowDisplayed(text: String, maxPresses: Int = 20) {
    repeat(maxPresses) {
        val shown = runCatching { onNodeWithText(text).assertIsDisplayed() }.isSuccess
        if (shown) return
        onRoot().performKeyInput { pressKey(Key.DirectionDown) }
    }
    onNodeWithText(text).assertIsDisplayed()
}
