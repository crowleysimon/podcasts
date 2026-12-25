package com.crowleysimon.podcasts

import android.content.Context
import android.view.KeyEvent
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.testing.dispatchKey
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.crowleysimon.podcasts.testing.robots.HintBarStyleFlowRobot

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class HintBarStyleFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val robot = HintBarStyleFlowRobot()

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun `the default style shows the hint bar`() {
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
        robot.awaitExactText("Play/Pause", timeoutMillis = 5_000)
    }

    @Test
    fun `driving the settings row to off hides the hint bar`() {
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
        robot.awaitExactText("More", timeoutMillis = 5_000)
        robot.clickText("More")
        robot.clickText("8 Settings")

        // The row cycles Default -> Compact -> Off. Drive it with OK rather than
        // writing the store, so the row's wiring and the rendering are both under
        // test; a store write would leave the row untested and pass even if the
        // row did nothing.
        robot.awaitExactText("Hint bar: Default", timeoutMillis = 5_000)
        robot.clickText("Hint bar: Default")
        robot.awaitExactText("Hint bar: Compact", timeoutMillis = 5_000)
        robot.clickText("Hint bar: Compact")
        robot.awaitExactText("Hint bar: Off", timeoutMillis = 5_000)

        pressBack()
        robot.awaitExactText("8 Settings", timeoutMillis = 5_000)
        pressBack()
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)

        robot.assertTextAbsent("Play/Pause")
    }

    private fun pressBack() {
        robot.runOnActivity { dispatchKey(KeyEvent.KEYCODE_BACK) }
        robot.waitForIdle()
    }

    @Test
    fun `tests use their own settings file`() {
        val shared = ApplicationProvider.getApplicationContext<Context>()
            .preferencesDataStoreFile("settings")

        assertFalse(
            "the production settings file was created during tests: $shared",
            shared.exists(),
        )
    }
}
