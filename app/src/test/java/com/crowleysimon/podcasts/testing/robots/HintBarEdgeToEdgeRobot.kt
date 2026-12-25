package com.crowleysimon.podcasts.testing.robots

import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.WindowInsets as OverriddenWindowInsets
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.onRoot
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import com.crowleysimon.podcasts.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals

/** Real MainActivity with v2 Compose rules and injected navigation-bar insets. */
class HintBarEdgeToEdgeRobot : PodcastsActivityRobot() {
    fun setContentWithNavigationBarPixels(navBarPx: Int, content: @Composable () -> Unit) {
        runOnUiThread {
            composeRule.activity.setContent {
                DeviceConfigurationOverride(
                    DeviceConfigurationOverride.OverriddenWindowInsets(
                        WindowInsetsCompat.Builder()
                            .setInsets(
                                WindowInsetsCompat.Type.navigationBars(),
                                Insets.of(0, 0, 0, navBarPx),
                            )
                            .build(),
                    ),
                ) { content() }
            }
        }
    }

    fun assertBackgroundReachesBottom(navBarPx: Int) {
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val centre = pixels.width / 2
        val bottom = pixels[centre, pixels.height - 2]
        // Inset above the bottom edge: inside the hint bar whether or not the
        // bar covers the navigation-bar strip (its text sits above it either
        // way), so this is the bar's own colour.
        val insideTheHintBar = pixels[centre, pixels.height - navBarPx - 2]
        val screenBackground = pixels[pixels.width - 2, 2]

        assertNotEquals(
            "the screen background must be visible somewhere other than the bar",
            screenBackground,
            insideTheHintBar,
        )
        assertEquals(
            "the hint bar's colour must extend down to the bottom of the screen",
            insideTheHintBar,
            bottom,
        )
    }
}
