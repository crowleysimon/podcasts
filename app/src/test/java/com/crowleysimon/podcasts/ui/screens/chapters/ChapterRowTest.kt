package com.crowleysimon.podcasts.ui.screens.chapters

import androidx.compose.material3.MaterialTheme
import com.crowleysimon.podcasts.data.ChapterEntity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.ChapterRowRobot

@RunWith(RobolectricTestRunner::class)
class ChapterRowTest {
    @get:Rule
    val robot = ChapterRowRobot()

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
        robot.setContent {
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

        robot.assertTagDisplayed("chapter-current-marker", useUnmergedTree = true)
        robot.assertTextDisplayed("Intro")
        robot.assertProgressBarDisplayed(0.5f, 0f..1f)
    }

    @Test
    fun `a non current chapter has no marker`() {
        robot.setContent {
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

        robot.assertTagAbsent("chapter-current-marker", useUnmergedTree = true)
        robot.assertProgressBarAbsent(0f, 0f..1f)
    }
}
