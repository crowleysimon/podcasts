package com.crowleysimon.podcasts

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.crowleysimon.family.ui.components.ScreenHeader
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import com.crowleysimon.podcasts.testing.robots.ScreenHeaderLayoutRobot

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreenHeaderLayoutTest {
    @get:Rule
    val robot = ScreenHeaderLayoutRobot()

    @Test
    fun aLongTitleKeepsTheSubtitleOnOneLine() {
        robot.setContent {
            MaterialTheme {
                ScreenHeader(
                    title = "Episode One - Chapters and Downloads",
                    subtitle = "Podcasts Walk Test",
                )
            }
        }

        val bounds = robot.displayedSubtitleBounds("Podcasts Walk Test")
        assertTrue("subtitle was squeezed to ${bounds.width}", bounds.width > 50.dp)
        assertTrue("subtitle wrapped to ${bounds.height}", bounds.height < 50.dp)
    }

    @Test
    fun aLongTitleAndSubtitleEachStayOnOneLineAtTheBindingWidth() {
        robot.setContent {
            MaterialTheme {
                Box(modifier = with(robot) { Modifier.strictWidth(200) }) {
                    ScreenHeader(
                        title = "Hacker News: Front Page",
                        subtitle = "https://example.com/feeds/a-very-long-feed-url-that-would-wrap-onto-multiple-lines",
                    )
                }
            }
        }

        val title = robot.textBounds("Hacker News: Front Page")
        assertTrue("title wrapped to ${title.height}", title.height < 40.dp)
        val subtitle = robot.textBounds("https://example.com/feeds/a-very-long-feed-url-that-would-wrap-onto-multiple-lines", substring = true)
        assertTrue("subtitle wrapped to ${subtitle.height}", subtitle.height < 24.dp)
    }

    @Test
    fun aTitleOnlyHeaderStaysOnOneLineAtTheBindingWidth() {
        robot.setContent {
            MaterialTheme {
                Box(modifier = with(robot) { Modifier.strictWidth(200) }) { ScreenHeader(title = "Hacker News: Front Page") }
            }
        }

        val title = robot.textBounds("Hacker News: Front Page")
        assertTrue("title wrapped to ${title.height}", title.height < 40.dp)
    }

    @Test
    fun aShortTitleLetsTheSubtitleUseTheRestOfTheRow() {
        robot.setContent {
            MaterialTheme {
                Box(modifier = with(robot) { Modifier.strictWidth(360) }) {
                    ScreenHeader(
                        title = "Actions",
                        subtitle = "https://example.com/feeds/a-very-long-feed-url-that-would-wrap-onto-multiple-lines",
                    )
                }
            }
        }

        val subtitle = robot.textBounds("https://example.com/feeds/a-very-long-feed-url-that-would-wrap-onto-multiple-lines", substring = true)
        // 360 dp row, 12 dp side padding = 336 dp content; half of it is 168 dp.
        assertTrue("subtitle stayed capped at ${subtitle.width}", subtitle.width > 200.dp)
    }
}
