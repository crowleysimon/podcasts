package com.crowleysimon.podcasts.ui.components

import com.crowleysimon.family.ui.components.HomeTabs

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class HomeTabsTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setTabs(onSelect: (Int) -> Unit = {}) {
        composeRule.setContent {
            MaterialTheme {
                var selected by remember { mutableIntStateOf(0) }
                HomeTabs(
                    labels = listOf("In progress", "New releases"),
                    selectedIndex = selected,
                    onSelect = {
                        selected = it
                        onSelect(it)
                    },
                )
            }
        }
    }

    @Test
    fun `the selected tab is marked and the other is not`() {
        setTabs()

        composeRule.onNodeWithText("In progress").assertIsSelected()
        composeRule.onNodeWithText("New releases").assertIsNotSelected()
    }

    @Test
    fun `tapping the inactive tab selects it`() {
        var selected = -1
        setTabs { selected = it }

        composeRule.onNodeWithText("New releases").performClick()

        assertEquals(1, selected)
        composeRule.onNodeWithText("New releases").assertIsSelected()
        composeRule.onNodeWithText("In progress").assertIsNotSelected()
    }

    @Test
    fun `the tabs never take d-pad focus`() {
        val rowFocus = FocusRequester()
        composeRule.setContent {
            MaterialTheme {
                Column(modifier = Modifier.fillMaxSize()) {
                    Text(
                        text = "row",
                        modifier = Modifier
                            .testTag("row")
                            .focusRequester(rowFocus)
                            .focusable(),
                    )
                    HomeTabs(
                        labels = listOf("In progress", "New releases"),
                        selectedIndex = 0,
                        onSelect = {},
                    )
                }
            }
        }
        composeRule.runOnIdle { rowFocus.requestFocus() }
        composeRule.waitForIdle()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }

        composeRule.onNodeWithTag("row").assertIsFocused()
    }
}
