package com.crowleysimon.podcasts

import androidx.compose.material3.MaterialTheme
import com.crowleysimon.podcasts.feed.ChapterRefresher
import com.crowleysimon.podcasts.ui.screens.chapters.ChaptersHeader
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.ChaptersHeaderRobot

@RunWith(RobolectricTestRunner::class)
class ChaptersHeaderTest {
    @get:Rule
    val robot = ChaptersHeaderRobot()

    @Test
    fun id3SourceIsShownWithItsSpecCasing() {
        robot.setContent { MaterialTheme { ChaptersHeader("ID3") } }

        robot.assertTextDisplayed("ID3", substring = true)
    }

    @Test
    fun podcastingSourceIsShownWithItsSpecCasing() {
        robot.setContent { MaterialTheme { ChaptersHeader(ChapterRefresher.CHAPTER_SOURCE) } }

        robot.assertTextDisplayed("Podcasting 2.0", substring = true)
    }
}
