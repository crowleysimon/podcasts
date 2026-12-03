package com.crowleysimon.podcasts.ui.screens.nowplaying

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * NowPlayingEmptyState has no non-obvious shortcuts, so its HintBar hides its
 * dock while keeping the weighted Spacer and bottom nav-bar inset intact.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class NowPlayingEmptyStateLayoutTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun emptyStateHidesTheHintBar() {
        compose.setContent { NowPlayingEmptyState(onBack = {}) }
        compose.waitForIdle()

        compose.onNodeWithText("Nothing is playing").assertIsDisplayed()
        compose.onNodeWithTag("hint-bar").assertDoesNotExist()
        compose.onNodeWithText("Back", substring = true).assertDoesNotExist()
    }
}
