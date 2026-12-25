package com.crowleysimon.podcasts.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.QueueListItem
import com.crowleysimon.podcasts.testing.installFakeImageLoader
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.QueueRowRobot

@RunWith(RobolectricTestRunner::class)
class QueueRowTest {
    @get:Rule
    val robot = QueueRowRobot()

    @Before
    fun installImages() {
        installFakeImageLoader(ApplicationProvider.getApplicationContext())
    }

    private fun item(imageUrl: String?) = QueueListItem(
        queueId = "q1",
        position = 0,
        addedAt = 1_000,
        episodeId = "e1",
        episodeTitle = "Episode",
        podcastId = "p1",
        podcastTitle = "Show",
        imageUrl = imageUrl,
        audioUrl = "https://example.com/e1.mp3",
        durationSeconds = 600,
        playbackPositionMs = 0,
        played = false,
        downloadState = "NONE",
        downloadPath = null,
    )

    private fun setRow(imageUrl: String?) {
        robot.setContent {
            MaterialTheme {
                QueueRow(item = item(imageUrl), focused = false, onClick = {})
            }
        }
    }

    @Test
    fun `artwork shows the queue image`() {
        setRow("https://example.com/e1.jpg")

        robot.assertTagDisplayed("queue-artwork", useUnmergedTree = true)
        robot.assertTagAbsent("artwork-placeholder", useUnmergedTree = true)
    }

    @Test
    fun `artwork shows the fallback when the queue has no image`() {
        setRow(null)

        robot.assertTagDisplayed("queue-artwork", useUnmergedTree = true)
        robot.assertTagDisplayed("artwork-placeholder", useUnmergedTree = true)
    }
}
