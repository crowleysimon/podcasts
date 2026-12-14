package com.crowleysimon.podcasts

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.podcasts.di.TestProductionBindings
import com.crowleysimon.podcasts.testing.dispatchKey
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(
    application = HiltTestApplication::class,
    sdk = [34],
    qualifiers = "w360dp-h800dp",
)
class MainActivityRecreationTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @After
    fun tearDown() {
        TestProductionBindings.reset()
    }

    @Test
    fun activityRecreationPreservesNavigationBackStack() {
        // Start on Home, navigate Home -> More -> Settings.
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }
        composeRule.waitUntilExactlyOneExists(hasText("8 Settings", substring = true), timeoutMillis = 5_000)
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_8) }
        composeRule.waitUntilExactlyOneExists(hasText("Theme: ", substring = true), timeoutMillis = 5_000)

        // Recreate Activity (simulates theme/config change or process death restoration).
        composeRule.activityRule.scenario.recreate()

        // User stays on Settings after recreation.
        composeRule.waitUntilExactlyOneExists(hasText("Theme: ", substring = true), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Theme: ", substring = true).assertIsDisplayed()

        // Pressing Back returns to More, then Home, proving the full stack was restored.
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitUntilExactlyOneExists(hasText("8 Settings", substring = true), timeoutMillis = 5_000)
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
    }
}
