package com.crowleysimon.podcasts

import androidx.compose.ui.test.hasText
import com.crowleysimon.podcasts.testing.robots.PodcastsAppRobot
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class LicenceNotesFlowTest {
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
    fun `settings opens the licence notes and the full text`() {
        app.home.awaitLoaded()
        app.moreMenu.openSettingsByKey()

        // Wrap up to Version, then Licences; OK opens the list.
        repeat(2) { app.dpadUp() }
        app.dpadCenter()
        composeRule.waitUntilExactlyOneExists(hasText("libraries", substring = true), timeoutMillis = 5_000)

        // The first row is the Apache licence; OK opens the full text.
        app.dpadCenter()
        composeRule.waitUntilExactlyOneExists(
            hasText("TERMS AND CONDITIONS", substring = true),
            timeoutMillis = 5_000,
        )
    }
}
