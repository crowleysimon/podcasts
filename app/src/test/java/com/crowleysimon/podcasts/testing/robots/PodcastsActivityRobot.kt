package com.crowleysimon.podcasts.testing.robots

import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.compose.ui.MotionDurationScale
import com.crowleysimon.podcasts.MainActivity
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.nextStartedIntent
/** App activity flows use the original v2 rule, delegated through this TestRule. */
open class PodcastsActivityRobot :
    ComposeRobot<AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>>() {

    override val composeRule = androidx.compose.ui.test.junit4.v2.createAndroidComposeRule<MainActivity>()

    fun styledBox(width: Int, height: Int = 480): Modifier = Modifier.width(width.dp).height(height.dp)

    /** This lambda executes the existing raw activity helpers on the original UI thread. */
    fun runOnActivity(action: MainActivity.() -> Unit) = composeRule.runOnUiThread {
        composeRule.activity.action()
    }

    fun onActivity(action: (MainActivity) -> Unit) = composeRule.activityRule.scenario.onActivity(action)
    fun recreate() = composeRule.activityRule.scenario.recreate()
    fun moveToState(state: Lifecycle.State) = composeRule.activityRule.scenario.moveToState(state)
    fun dispatchKey(keyCode: Int) = composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode) }
    fun string(resource: Int): String = composeRule.activity.getString(resource)
    fun shadowActivity() = org.robolectric.Shadows.shadowOf(composeRule.activity)
    fun nextStartedIntentAction(): String? = composeRule.activity.nextStartedIntent()?.action
    fun nextStartedIntent() = composeRule.activity.nextStartedIntent()
    fun deliverIncomingIntent(intent: android.content.Intent) = runOnActivity { handleIncomingIntent(intent) }
    fun lifecycleState(): Lifecycle.State = composeRule.activity.lifecycle.currentState
    fun isFinishing(): Boolean = composeRule.activity.isFinishing
    fun registerOutputStream(uri: android.net.Uri, stream: java.io.OutputStream) =
        org.robolectric.Shadows.shadowOf(composeRule.activity.contentResolver).registerOutputStream(uri, stream)

    /** Launch real MainActivity content on the original UI thread. */
    fun setActivityContent(content: @Composable () -> Unit) {
        composeRule.runOnUiThread { composeRule.activity.setContent(content = content) }
    }
}

/** Preserve the intent's source, real ActivityScenarioRule and activity-provider bridge exactly. */
class IncomingIntentFlowRobot(initialUrl: String) : PodcastsActivityRobot() {
    @Suppress("DEPRECATION")
    override val composeRule = AndroidComposeTestRule(
        activityRule = ActivityScenarioRule<MainActivity>(
            android.content.Intent(android.content.Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(android.content.Intent.EXTRA_TEXT, initialUrl),
        ),
        activityProvider = { rule ->
            var activity: MainActivity? = null
            rule.scenario.onActivity { activity = it }
            requireNotNull(activity)
        },
    )

    fun deliverIntent(intent: android.content.Intent) = runOnActivity { handleIncomingIntent(intent) }
}

/** Preserve the one-timescale effect context and deprecation from the original manual-clock test. */
class HomeTabSwitchAnimationRobot : PodcastsActivityRobot() {
    @Suppress("DEPRECATION")
    override val composeRule = androidx.compose.ui.test.junit4.v2.createAndroidComposeRule<MainActivity>(
        effectContext = object : MotionDurationScale {
            override val scaleFactor: Float = 1f
        },
    )

    fun measureSharedRowTopPositions(title: String): List<Dp> {
        composeRule.mainClock.autoAdvance = false
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        val positions = (1..24).map {
            composeRule.mainClock.advanceTimeByFrame()
            textBounds(title).top
        }
        composeRule.mainClock.autoAdvance = true
        return positions
    }

    fun measureFocusRingByFrame(title: String): List<Triple<Int, Int, Int>> {
        composeRule.mainClock.autoAdvance = false
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        val borders = (1..10).map {
            composeRule.mainClock.advanceTimeByFrame()
            focusBorderPixel(title)
        }
        composeRule.mainClock.autoAdvance = true
        return borders
    }

    /** Original pixel location, density conversion, map sampling and float-to-8-bit channels. */
    private fun focusBorderPixel(title: String): Triple<Int, Int, Int> {
        val bounds = composeRule.onNode(androidx.compose.ui.test.hasText(title)).getUnclippedBoundsInRoot()
        val density = composeRule.density
        val listLeft = composeRule.onNode(androidx.compose.ui.test.hasTestTag("home-list"))
            .getUnclippedBoundsInRoot().left
        val x = with(density) { (listLeft + 7.dp).toPx() }.toInt()
        val centerY = (bounds.top + bounds.bottom) / 2
        val y = with(density) { centerY.toPx() }.toInt()
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val color = pixels[x.coerceIn(0, pixels.width - 1), y.coerceIn(0, pixels.height - 1)]
        return Triple((color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt())
    }
}
