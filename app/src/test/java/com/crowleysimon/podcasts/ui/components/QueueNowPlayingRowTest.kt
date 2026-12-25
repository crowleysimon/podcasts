package com.crowleysimon.podcasts.ui.components

import androidx.compose.material3.MaterialTheme
import com.crowleysimon.podcasts.data.QueueListItem
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.QueueNowPlayingRowRobot

@RunWith(RobolectricTestRunner::class)
class QueueNowPlayingRowTest {
    @get:Rule
    val robot = QueueNowPlayingRowRobot()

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
        robot.setContent {
            MaterialTheme {
                QueueNowPlayingRow(
                    item = item(),
                    positionMs = 90_000,
                    focused = false,
                    onClick = {},
                )
            }
        }

        robot.assertTextDisplayed("Now playing: Episode")
        robot.assertTextDisplayed("Show · 1:30")
    }

    @Test
    fun `click opens now playing`() {
        var clicked = false
        robot.setContent {
            MaterialTheme {
                QueueNowPlayingRow(
                    item = item(),
                    positionMs = 0,
                    focused = false,
                    onClick = { clicked = true },
                )
            }
        }

        robot.clickText("Now playing: Episode")

        assertTrue(clicked)
    }
}
