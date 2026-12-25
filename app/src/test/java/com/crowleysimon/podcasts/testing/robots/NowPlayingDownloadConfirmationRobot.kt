package com.crowleysimon.podcasts.testing.robots

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onRoot
import com.crowleysimon.podcasts.ui.theme.podcastsAccents
import com.crowleysimon.podcasts.ui.theme.podcastsColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

class NowPlayingDownloadConfirmationRobot : ScreenTestHarness() {
    fun assertDownloadLabelIsDestructive() {
        val bounds = composeRule.onNode(hasText("Download: delete")).getUnclippedBoundsInRoot()
        val density = composeRule.density
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val left = with(density) { bounds.left.toPx() }.toInt().coerceIn(0, pixels.width - 1)
        val right = with(density) { bounds.right.toPx() }.toInt().coerceIn(left, pixels.width - 1)
        val top = with(density) { bounds.top.toPx() }.toInt().coerceIn(0, pixels.height - 1)
        val bottom = with(density) { bounds.bottom.toPx() }.toInt().coerceIn(top, pixels.height - 1)
        val error = podcastsColorScheme(darkTheme = false).error.toArgb()
        val success = podcastsAccents(darkTheme = false).success.toArgb()
        var errorPixels = 0
        var successPixels = 0
        for (y in top..bottom) {
            for (x in left..right) {
                when (pixels[x, y].toArgb()) {
                    error -> errorPixels++
                    success -> successPixels++
                }
            }
        }
        assertTrue("the Delete download label is not painted in the error colour", errorPixels > 0)
        assertEquals("the Delete download label must not use the success colour", 0, successPixels)
    }
}
