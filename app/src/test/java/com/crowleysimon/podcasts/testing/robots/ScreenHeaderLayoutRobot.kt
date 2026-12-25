package com.crowleysimon.podcasts.testing.robots

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.getUnclippedBoundsInRoot

class ScreenHeaderLayoutRobot : ScreenTestHarness() {
    fun displayedSubtitleBounds(text: String): MeasuredRect =
        composeRule.onNode(hasText(text, substring = true)).let {
            it.assertIsDisplayed()
            it.getUnclippedBoundsInRoot().plain()
        }
}
