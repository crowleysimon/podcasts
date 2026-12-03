package com.crowleysimon.podcasts.ui.screens.chapters

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.podcasts.data.ChapterEntity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChapterRowTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun chapter() = ChapterEntity(
        id = "e1_10000",
        episodeId = "e1",
        startMs = 10_000,
        title = "Intro",
        imageUrl = null,
        source = "PODCASTING_2_0",
        fetchedAt = 1_000,
    )

    @Test
    fun `the current chapter shows a primary bar and progress`() {
        composeRule.setContent {
            MaterialTheme {
                ChapterRow(
                    chapter = chapter(),
                    current = true,
                    progress = 0.5f,
                    focused = false,
                    onClick = {},
                )
            }
        }

        composeRule.onNodeWithTag("chapter-current-marker", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Intro").assertIsDisplayed()
        composeRule
            .onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.5f, 0f..1f)))
            .assertIsDisplayed()
    }

    @Test
    fun `a non current chapter has no marker`() {
        composeRule.setContent {
            MaterialTheme {
                ChapterRow(
                    chapter = chapter(),
                    current = false,
                    progress = 0f,
                    focused = false,
                    onClick = {},
                )
            }
        }

        composeRule.onNodeWithTag("chapter-current-marker", useUnmergedTree = true).assertDoesNotExist()
        composeRule
            .onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0f, 0f..1f)))
            .assertDoesNotExist()
    }
}
