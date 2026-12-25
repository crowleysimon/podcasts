package com.crowleysimon.podcasts

import android.view.KeyEvent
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
import com.crowleysimon.podcasts.testing.robots.MainActivityRecreationRobot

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
    val robot = MainActivityRecreationRobot()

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
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
        robot.dispatchKey(KeyEvent.KEYCODE_STAR)
        robot.awaitExactText("8 Settings", substring = true, timeoutMillis = 5_000)
        robot.runOnActivity { dispatchKey(KeyEvent.KEYCODE_8) }
        robot.awaitExactText("Theme: ", substring = true, timeoutMillis = 5_000)

        // Recreate Activity (simulates theme/config change or process death restoration).
        robot.recreate()

        // User stays on Settings after recreation.
        robot.awaitExactText("Theme: ", substring = true, timeoutMillis = 5_000)
        robot.assertTextDisplayed("Theme: ", substring = true)

        // Pressing Back returns to More, then Home, proving the full stack was restored.
        robot.runOnActivity { onBackPressedDispatcher.onBackPressed() }
        robot.awaitExactText("8 Settings", substring = true, timeoutMillis = 5_000)
        robot.runOnActivity { onBackPressedDispatcher.onBackPressed() }
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
    }
}
