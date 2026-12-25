package com.crowleysimon.podcasts.ui.components

import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.height
import com.crowleysimon.family.ui.components.FamilyHintBarStyle
import com.crowleysimon.family.ui.components.LocalFamilyHintBarStyle
import com.crowleysimon.podcasts.MainActivity
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.screens.subscriptions.SubscriptionsScreen
import com.crowleysimon.podcasts.ui.theme.PodcastsTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.crowleysimon.podcasts.testing.robots.HintBarRobot

/**
 * Subscriptions is a real screen whose hint bar carries two hints. Rendering it
 * keeps the test compiling when the production change is reverted, so the
 * compact height is measured as a failing assertion rather than a missing
 * symbol. At 320 dp the shared bar's compact mode was only ~8 dp shorter; the
 * app's compact bar must be at least 10 dp shorter and keep labels on one line.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class HintBarTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val robot = HintBarRobot()

    private val playerLabel: String
        get() = robot.string(R.string.hint_player)

    private val moreLabel: String
        get() = robot.string(R.string.hint_more)

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    private fun show(width: Dp, style: MutableState<FamilyHintBarStyle>) {
        val navigator = Navigator()
        val controller = AppController(navigator)
        robot.setActivityContent {
            PodcastsTheme(darkTheme = false) {
                CompositionLocalProvider(LocalFamilyHintBarStyle provides style.value) {
                    Box(modifier = with(robot) { with(robot) { Modifier.strictWidth(width) }.strictHeight(480.dp) }) {
                        SubscriptionsScreen(navigator = navigator, controller = controller)
                    }
                }
            }
        }
        robot.awaitAnyText(playerLabel, timeoutMillis = 5_000)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compactIsAtLeast10dpShorterAndKeepsLabelsOnOneLineAt320dp() {
        val style = mutableStateOf(FamilyHintBarStyle.DEFAULT)
        show(width = 320.dp, style = style)

        val default = robot.tagBounds("hint-bar")
        val defaultHeight = default.bottom - default.top

        robot.runOnUiThread { style.value = FamilyHintBarStyle.COMPACT }
        robot.waitForIdle()

        val compact = robot.tagBounds("hint-bar")
        val compactHeight = compact.bottom - compact.top

        assertTrue(
            "compact $compactHeight should be at least 10dp shorter than default $defaultHeight",
            defaultHeight - compactHeight >= 10.dp,
        )
        listOf(playerLabel, moreLabel).forEach { label ->
            val bounds = robot.textBounds(label)
            assertTrue("compact label $label wrapped to ${bounds.height}", bounds.height < 24.dp)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun bothStylesRenderEveryKeyAndLabelAt200dp() {
        val style = mutableStateOf(FamilyHintBarStyle.DEFAULT)
        show(width = 200.dp, style = style)

        assertBarShowsEveryHint()

        robot.runOnUiThread { style.value = FamilyHintBarStyle.COMPACT }
        robot.waitForIdle()

        assertBarShowsEveryHint()
    }

    private fun assertBarShowsEveryHint() {
        robot.assertTagExists("hint-#")
        robot.assertTagExists("hint-*")
        robot.assertTextExists(playerLabel)
        robot.assertTextExists(moreLabel)
    }
}
