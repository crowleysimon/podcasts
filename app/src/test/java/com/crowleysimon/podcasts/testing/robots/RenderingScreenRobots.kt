package com.crowleysimon.podcasts.testing.robots

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import com.crowleysimon.podcasts.ui.theme.podcastsColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

open class EpisodeScreenRobot : ScreenTestHarness() {
    fun textLayoutFor(text: String): TextLayoutMeasurements {
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNode(hasText(text))
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single().measurements()
    }

    fun assertFocusRingAndFill(text: String) {
        val bounds = composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText(text, substring = true)),
            useUnmergedTree = true,
        ).getUnclippedBoundsInRoot()
        val density = composeRule.density
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val y = with(density) { ((bounds.top + bounds.bottom) / 2).toPx() }.toInt()
            .coerceIn(0, pixels.height - 1)
        val left = with(density) { bounds.left.toPx() }.toInt().coerceIn(0, pixels.width - 1)
        // The semantics bounds may sit either side of the row's 8dp inset, so
        // scan past the inset and 2dp primary stroke instead of assuming an edge.
        val right = with(density) { (bounds.left + 12.dp).toPx() }.toInt()
            .coerceIn(left, pixels.width - 1)
        val scheme = podcastsColorScheme(darkTheme = false)
        val primary = scheme.primary.toArgb()
        val borderX = (left..right).firstOrNull { x -> pixels[x, y].toArgb() == primary }
        assertTrue("$text has no primary focus ring", borderX != null)
        val fillX = (borderX!! + with(density) { 2.dp.toPx() }.toInt() + 2)
            .coerceAtMost(pixels.width - 1)
        assertEquals(
            "$text should sit on the focused container fill",
            scheme.surfaceContainerHigh.toArgb(),
            pixels[fillX, y].toArgb(),
        )
    }
}
