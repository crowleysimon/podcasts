package com.crowleysimon.podcasts.ui.screens.licences

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LicenceTextScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `the full licence text renders`() {
        composeRule.setContent {
            MaterialTheme {
                LicenceTextScreen(licenceId = "apache-2.0", onClose = {})
            }
        }

        composeRule.waitUntilExactlyOneExists(
            hasText("Version 2.0, January 2004", substring = true),
            timeoutMillis = 5_000,
        )
    }

    @Test
    fun `an unknown licence shows a message instead of crashing`() {
        composeRule.setContent {
            MaterialTheme {
                LicenceTextScreen(licenceId = "not-a-licence", onClose = {})
            }
        }

        composeRule.waitUntilExactlyOneExists(
            hasText("Licence text not available"),
            timeoutMillis = 5_000,
        )
    }

    @Test
    fun `the hint bar is hidden when the licence is unavailable`() {
        composeRule.setContent {
            MaterialTheme {
                LicenceTextScreen(licenceId = "not-a-licence", onClose = {})
            }
        }

        composeRule.waitUntilExactlyOneExists(
            hasText("Licence text not available"),
            timeoutMillis = 5_000,
        )

        composeRule.onNodeWithTag("hint-bar").assertDoesNotExist()
    }
}
