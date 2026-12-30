package com.crowleysimon.podcasts

import android.content.Context
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.testing.robots.PodcastsAppRobot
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

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class HintBarStyleFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val app = PodcastsAppRobot()

    private val composeRule get() = app.composeRule

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun `the default style shows the hint bar`() {
        app.home.awaitLoaded()
        composeRule.waitUntilExactlyOneExists(hasText("Play/Pause"), timeoutMillis = 5_000)
    }

    @Test
    fun `driving the settings row to off hides the hint bar`() {
        app.home.awaitLoaded()
        app.moreMenu.openSettings()

        // The row cycles Default -> Compact -> Off. Drive it with OK rather than
        // writing the store, so the row's wiring and the rendering are both under
        // test; a store write would leave the row untested and pass even if the
        // row did nothing.
        composeRule.waitUntilExactlyOneExists(hasText("Hint bar: Default"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Hint bar: Default").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Hint bar: Compact"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Hint bar: Compact").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Hint bar: Off"), timeoutMillis = 5_000)

        app.back()
        app.waitForIdle()
        composeRule.waitUntilExactlyOneExists(hasText("8 Settings"), timeoutMillis = 5_000)
        app.back()
        app.waitForIdle()
        app.home.awaitLoaded()

        composeRule.onNodeWithText("Play/Pause").assertDoesNotExist()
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
