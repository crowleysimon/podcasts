package com.crowleysimon.podcasts.ui.components

import com.crowleysimon.family.ui.components.DpadList

import androidx.compose.material3.Text
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.DpadListFocusRobot

@RunWith(RobolectricTestRunner::class)
class DpadListFocusTest {
    @get:Rule
    val robot = DpadListFocusRobot()

    private fun setList(autoFocus: Boolean) {
        val focusRequester = robot.newFocusRequester()
        robot.setContent {
            DpadList(
                items = listOf("one", "two"),
                keyOf = { it },
                selectedIndex = 0,
                onSelectedIndexChange = {},
                onConfirm = {},
                autoFocus = autoFocus,
                focusRequester = focusRequester,
            ) { item, focused ->
                Text(if (focused) "$item focused" else item)
            }
        }
    }

    @Test
    fun `the selected row is not drawn focused while the list is unfocused`() {
        setList(autoFocus = false)

        robot.assertTextAbsent("one focused")
        robot.assertTextDisplayed("one")
    }

    @Test
    fun `the selected row is drawn focused once the list has focus`() {
        setList(autoFocus = true)

        robot.assertTextDisplayed("one focused")
    }

    @Test
    fun `a stale selected index does not crash on Up`() {
        var selected = 5
        robot.setContent {
            DpadList(
                items = listOf("a", "b"),
                keyOf = { it },
                selectedIndex = selected,
                onSelectedIndexChange = { selected = it },
                onConfirm = {},
            ) { item, _ -> Text(item) }
        }

        robot.pressDirectionUp()

        robot.runOnIdle { assertEquals(1, selected) }
    }
}
