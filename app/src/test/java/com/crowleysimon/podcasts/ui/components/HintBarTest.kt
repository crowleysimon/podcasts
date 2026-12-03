package com.crowleysimon.podcasts.ui.components

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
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
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val playerLabel: String
        get() = composeRule.activity.getString(R.string.hint_player)

    private val moreLabel: String
        get() = composeRule.activity.getString(R.string.hint_more)

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    private fun show(width: Dp, style: MutableState<FamilyHintBarStyle>) {
        val navigator = Navigator()
        val controller = AppController(navigator)
        composeRule.runOnUiThread {
            composeRule.activity.setContent {
                PodcastsTheme(darkTheme = false) {
                    CompositionLocalProvider(LocalFamilyHintBarStyle provides style.value) {
                        Box(modifier = Modifier.width(width).height(480.dp)) {
                            SubscriptionsScreen(navigator = navigator, controller = controller)
                        }
                    }
                }
            }
        }
        composeRule.waitUntilAtLeastOneExists(hasText(playerLabel), timeoutMillis = 5_000)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compactIsAtLeast10dpShorterAndKeepsLabelsOnOneLineAt320dp() {
        val style = mutableStateOf(FamilyHintBarStyle.DEFAULT)
        show(width = 320.dp, style = style)

        val default = composeRule.onNodeWithTag("hint-bar").getUnclippedBoundsInRoot()
        val defaultHeight = default.bottom - default.top

        composeRule.runOnUiThread { style.value = FamilyHintBarStyle.COMPACT }
        composeRule.waitForIdle()

        val compact = composeRule.onNodeWithTag("hint-bar").getUnclippedBoundsInRoot()
        val compactHeight = compact.bottom - compact.top

        assertTrue(
            "compact $compactHeight should be at least 10dp shorter than default $defaultHeight",
            defaultHeight - compactHeight >= 10.dp,
        )
        listOf(playerLabel, moreLabel).forEach { label ->
            val bounds = composeRule.onNodeWithText(label).getUnclippedBoundsInRoot()
            assertTrue("compact label $label wrapped to ${bounds.height}", bounds.height < 24.dp)
        }
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun bothStylesRenderEveryKeyAndLabelAt200dp() {
        val style = mutableStateOf(FamilyHintBarStyle.DEFAULT)
        show(width = 200.dp, style = style)

        assertBarShowsEveryHint()

        composeRule.runOnUiThread { style.value = FamilyHintBarStyle.COMPACT }
        composeRule.waitForIdle()

        assertBarShowsEveryHint()
    }

    private fun assertBarShowsEveryHint() {
        composeRule.onNodeWithTag("hint-#").assertExists()
        composeRule.onNodeWithTag("hint-*").assertExists()
        composeRule.onNodeWithText(playerLabel).assertExists()
        composeRule.onNodeWithText(moreLabel).assertExists()
    }
}
