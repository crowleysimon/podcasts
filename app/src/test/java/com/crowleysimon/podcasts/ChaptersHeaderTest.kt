package com.crowleysimon.podcasts

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.crowleysimon.podcasts.feed.ChapterRefresher
import com.crowleysimon.podcasts.ui.screens.chapters.ChaptersHeader
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChaptersHeaderTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun id3SourceIsShownWithItsSpecCasing() {
        composeRule.setContent { MaterialTheme { ChaptersHeader("ID3") } }

        composeRule.onNode(hasText("ID3", substring = true)).assertIsDisplayed()
    }

    @Test
    fun podcastingSourceIsShownWithItsSpecCasing() {
        composeRule.setContent { MaterialTheme { ChaptersHeader(ChapterRefresher.CHAPTER_SOURCE) } }

        composeRule.onNode(hasText("Podcasting 2.0", substring = true)).assertIsDisplayed()
    }
}
