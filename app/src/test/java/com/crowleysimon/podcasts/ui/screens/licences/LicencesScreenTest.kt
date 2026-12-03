package com.crowleysimon.podcasts.ui.screens.licences

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.pressKey
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LicencesScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun show(onOpenLicence: (LicenceKind) -> Unit = {}) {
        composeRule.setContent {
            MaterialTheme {
                LicencesScreen(onOpenLicence = onOpenLicence, onClose = {})
            }
        }
        composeRule.waitUntilExactlyOneExists(hasText("Open source licences"), timeoutMillis = 5_000)
    }

    @Test
    fun `the licence rows open the full texts`() {
        var opened: LicenceKind? = null
        show { opened = it }

        assertEquals(3, composeRule.onAllNodesWithText("Full text").fetchSemanticsNodes().size)
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        assertEquals(LicenceKind.APACHE_2, opened)
    }

    @Test
    fun `libraries are listed with their licence`() {
        show()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("jsoup"))
        composeRule.onNodeWithText("jsoup").assertIsDisplayed()

        composeRule.onNode(hasScrollAction()).performScrollToNode(hasText("Robolectric"))
        composeRule.onNodeWithText("Robolectric").assertIsDisplayed()
    }
}
