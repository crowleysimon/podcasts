package com.crowleysimon.podcasts.ui.components

import com.crowleysimon.family.ui.components.DpadList

import androidx.compose.material3.Text
import com.crowleysimon.podcasts.testing.robots.RobotKey
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.DpadListNumberRobot

@RunWith(RobolectricTestRunner::class)
class DpadListNumberTest {
    @get:Rule
    val robot = DpadListNumberRobot()

    @Test
    fun `number keys confirm only the numbered items`() {
        val confirmed = mutableListOf<String>()
        robot.setContent {
            DpadList(
                items = listOf("one", "two", "three"),
                keyOf = { it },
                selectedIndex = 0,
                onSelectedIndexChange = {},
                onConfirm = { confirmed += it },
                numberedItems = 2,
            ) { item, _ -> Text(item) }
        }

        robot.pressKey(RobotKey.One)
        robot.pressKey(RobotKey.Two)
        robot.pressKey(RobotKey.Three)

        assertEquals(listOf("one", "two"), confirmed)
    }
}
