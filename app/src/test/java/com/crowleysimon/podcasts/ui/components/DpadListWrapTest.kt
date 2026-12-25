package com.crowleysimon.podcasts.ui.components

import com.crowleysimon.family.ui.components.DpadList

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.crowleysimon.podcasts.testing.robots.RobotKey
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.DpadListWrapRobot

@RunWith(RobolectricTestRunner::class)
class DpadListWrapTest {
    @get:Rule
    val robot = DpadListWrapRobot()

    private fun setList(
        items: List<String>,
        wrapUp: Boolean = true,
        selectable: (String) -> Boolean = { true },
    ) {
        robot.setContent {
            var selected by remember { mutableIntStateOf(0) }
            DpadList(
                items = items,
                keyOf = { it },
                selectedIndex = selected,
                onSelectedIndexChange = { selected = it },
                onConfirm = {},
                wrapUp = wrapUp,
                isSelectable = selectable,
            ) { item, focused ->
                Text(if (focused) "$item focused" else item)
            }
        }
    }

    private fun press(key: RobotKey) {
        robot.pressKey(key)
    }

    @Test
    fun `down at the last row wraps to the first`() {
        setList(listOf("a", "b", "c"))

        press(RobotKey.DirectionDown)
        press(RobotKey.DirectionDown)
        press(RobotKey.DirectionDown)

        robot.assertTextDisplayed("a focused")
    }

    @Test
    fun `up at the first row wraps to the last`() {
        setList(listOf("a", "b", "c"))

        press(RobotKey.DirectionUp)

        robot.assertTextDisplayed("c focused")
    }

    @Test
    fun `up at the first row does not wrap when wrapUp is false`() {
        setList(listOf("a", "b", "c"), wrapUp = false)

        press(RobotKey.DirectionUp)

        robot.assertTextDisplayed("a focused")
        robot.assertTextAbsent("c focused")
    }

    @Test
    fun `down wraps past a non-selectable last row`() {
        setList(listOf("a", "b", "c"), selectable = { it != "c" })

        press(RobotKey.DirectionDown)
        press(RobotKey.DirectionDown)

        robot.assertTextDisplayed("a focused")
    }

    @Test
    fun `up wraps past a non-selectable first row`() {
        setList(listOf("a", "b", "c"), selectable = { it != "a" })

        press(RobotKey.DirectionUp)

        robot.assertTextDisplayed("c focused")
    }

    @Test
    fun `a single row list does not crash on wrap`() {
        setList(listOf("a"))

        press(RobotKey.DirectionDown)
        press(RobotKey.DirectionUp)

        robot.assertTextDisplayed("a focused")
    }

    @Test
    fun `an empty list does not crash on wrap`() {
        setList(emptyList())

        press(RobotKey.DirectionDown)
        press(RobotKey.DirectionUp)
    }
}
