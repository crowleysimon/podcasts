package com.crowleysimon.podcasts.ui.screens.more

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.crowleysimon.podcasts.feed.OpmlFeed
import com.crowleysimon.podcasts.ui.components.MoreAction
import com.crowleysimon.podcasts.ui.components.MoreActionList
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MoreScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `failed rows render and retry on click`() {
        val feeds = listOf(
            OpmlFeed("Feed A", "https://a.example/feed.xml", null),
            OpmlFeed("Feed B", "https://b.example/feed.xml", null),
        )
        val retried = mutableListOf<OpmlFeed>()
        val actions = failedFeedActions(feeds, "Failed: %1\$s — OK to retry") { retried += it }

        composeRule.setContent {
            MaterialTheme {
                MoreActionList(
                    actions = actions,
                    selectedIndex = 1,
                    onSelectedIndexChange = {},
                    modifier = Modifier,
                )
            }
        }

        composeRule.onNodeWithText("1 Failed: Feed A — OK to retry").assertIsDisplayed()
        composeRule.onNodeWithText("2 Failed: Feed B — OK to retry").assertIsDisplayed()

        composeRule.onNodeWithText("2 Failed: Feed B — OK to retry").performClick()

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

        composeRule.setContent {
            MaterialTheme {
                MoreActionList(
                    actions = actions,
                    selectedIndex = 0,
                    onSelectedIndexChange = {},
                    modifier = Modifier,
                )
            }
        }

        composeRule.onNodeWithText("1 Refresh now").assertIsDisplayed()
        composeRule.onRoot().performKeyInput { pressKey(Key.Two) }

        assertEquals(listOf("queue"), triggered)
    }

    @Test
    fun `duplicate failed feeds keep distinct keys`() {
        val feed = OpmlFeed("Feed", "https://a.example/feed.xml", null)

        val actions = failedFeedActions(listOf(feed, feed), "Failed: %1\$s — OK to retry") {}

        assertEquals(actions.size, actions.map { it.key }.distinct().size)
    }
}
