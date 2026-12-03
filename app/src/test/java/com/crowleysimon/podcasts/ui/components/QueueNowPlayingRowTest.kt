package com.crowleysimon.podcasts.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.podcasts.data.QueueListItem
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class QueueNowPlayingRowTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun item() = QueueListItem(
        queueId = "q1",
        position = 0,
        addedAt = 1_000,
        episodeId = "e1",
        episodeTitle = "Episode",
        podcastId = "p1",
        podcastTitle = "Show",
        imageUrl = null,
        audioUrl = "https://example.com/e1.mp3",
        durationSeconds = 600,
        playbackPositionMs = 0,
        played = false,
        downloadState = "NONE",
        downloadPath = null,
    )

    @Test
    fun `shows the show name and elapsed playback position`() {
        composeRule.setContent {
            MaterialTheme {
                QueueNowPlayingRow(
                    item = item(),
                    positionMs = 90_000,
                    focused = false,
                    onClick = {},
                )
            }
        }

        composeRule.onNodeWithText("Now playing: Episode").assertIsDisplayed()
        composeRule.onNodeWithText("Show · 1:30").assertIsDisplayed()
    }

    @Test
    fun `click opens now playing`() {
        var clicked = false
        composeRule.setContent {
            MaterialTheme {
                QueueNowPlayingRow(
                    item = item(),
                    positionMs = 0,
                    focused = false,
                    onClick = { clicked = true },
                )
            }
        }

        composeRule.onNodeWithText("Now playing: Episode").performClick()

        assertTrue(clicked)
    }
}
