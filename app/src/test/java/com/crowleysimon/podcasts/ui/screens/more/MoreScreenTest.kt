package com.crowleysimon.podcasts.ui.screens.more

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import com.crowleysimon.podcasts.testing.robots.RobotKey
import com.crowleysimon.podcasts.feed.OpmlFeed
import com.crowleysimon.podcasts.ui.components.MoreAction
import com.crowleysimon.podcasts.ui.components.MoreActionList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.MoreScreenRobot

@RunWith(RobolectricTestRunner::class)
class MoreScreenTest {
    @get:Rule
    val robot = MoreScreenRobot()

    @Test
    fun `failed rows render and retry on click`() {
        val feeds = listOf(
            OpmlFeed("Feed A", "https://a.example/feed.xml", null),
            OpmlFeed("Feed B", "https://b.example/feed.xml", null),
        )
        val retried = mutableListOf<OpmlFeed>()
        val actions = failedFeedActions(feeds, "Failed: %1\$s — OK to retry") { retried += it }

        robot.setContent {
            MaterialTheme {
                MoreActionList(
                    actions = actions,
                    selectedIndex = 1,
                    onSelectedIndexChange = {},
                    modifier = Modifier,
                )
            }
        }

        robot.assertTextDisplayed("1 Failed: Feed A — OK to retry")
        robot.assertTextDisplayed("2 Failed: Feed B — OK to retry")

        robot.clickText("2 Failed: Feed B — OK to retry")

        assertEquals(listOf(feeds[1]), retried)
    }

    @Test
    fun `actions are numbered and number keys trigger them`() {
        val triggered = mutableListOf<String>()
        val actions = listOf(
            MoreAction("refresh", "Refresh now", { triggered += "refresh" }),
            MoreAction("queue", "Queue", { triggered += "queue" }),
            MoreAction("subscriptions", "Subscriptions", { triggered += "subscriptions" }),
        )

        robot.setContent {
            MaterialTheme {
                MoreActionList(
                    actions = actions,
                    selectedIndex = 0,
                    onSelectedIndexChange = {},
                    modifier = Modifier,
                )
            }
        }

        robot.assertTextDisplayed("1 Refresh now")
        robot.pressKey(RobotKey.Two)

        assertEquals(listOf("queue"), triggered)
    }

    @Test
    fun `duplicate failed feeds keep distinct keys`() {
        val feed = OpmlFeed("Feed", "https://a.example/feed.xml", null)

        val actions = failedFeedActions(listOf(feed, feed), "Failed: %1\$s — OK to retry") {}

        assertEquals(actions.size, actions.map { it.key }.distinct().size)
    }
}
