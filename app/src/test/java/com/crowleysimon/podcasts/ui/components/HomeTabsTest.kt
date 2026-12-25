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
import com.crowleysimon.podcasts.testing.robots.RobotKey
import androidx.compose.ui.platform.testTag
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.HomeTabsRobot

@RunWith(RobolectricTestRunner::class)
class HomeTabsTest {
    @get:Rule
    val robot = HomeTabsRobot()

    private fun setTabs(onSelect: (Int) -> Unit = {}) {
        robot.setContent {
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

        robot.assertTextSelected("In progress")
        robot.assertTextNotSelected("New releases")
    }

    @Test
    fun `tapping the inactive tab selects it`() {
        var selected = -1
        setTabs { selected = it }

        robot.clickText("New releases")

        assertEquals(1, selected)
        robot.assertTextSelected("New releases")
        robot.assertTextNotSelected("In progress")
    }

    @Test
    fun `the tabs never take d-pad focus`() {
        val rowFocus = robot.newFocusRequester()
        robot.setContent {
            MaterialTheme {
                Column(modifier = Modifier.fillMaxSize()) {
                    Text(
                        text = "row",
                        modifier = with(robot) { Modifier
                            .testTag("row")
                            .hostFocusRequester(rowFocus) }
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
        robot.requestFocusFromIdle(rowFocus)
        robot.waitForIdle()

        robot.pressDirectionDown()

        robot.assertTagFocused("row")
    }
}
