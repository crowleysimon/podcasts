package com.crowleysimon.podcasts

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.ui.components.MiniPlayer
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.MiniPlayerFocusRobot

@RunWith(RobolectricTestRunner::class)
class MiniPlayerFocusTest {
    @get:Rule
    val robot = MiniPlayerFocusRobot()

    private fun episode() = EpisodeEntity(
        id = "e1",
        podcastId = "p1",
        guid = "e1",
        title = "Episode",
        descriptionHtml = null,
        link = null,
        audioUrl = "https://example.com/e1.mp3",
        audioLengthBytes = null,
        audioMimeType = null,
        durationSeconds = 600,
        publishedAt = 1_000,
        imageUrl = null,
        seasonNumber = null,
        episodeNumber = null,
        chaptersUrl = null,
        played = false,
        playedAt = null,
        playbackPositionMs = 0,
        lastPlayedAt = null,
        speedOverride = null,
        downloadState = "NONE",
        downloadPath = null,
        downloadedBytes = 0,
        downloadTotalBytes = null,
        downloadError = null,
        firstSeenAt = 1_000,
        updatedAt = 1_000,
    )

    @Test
    fun miniPlayerIsNotFocusable() {
        val rowFocus = robot.newFocusRequester()
        var miniPlayerHasFocus = false
        robot.setContent {
            MaterialTheme {
                Column {
                    Text(
                        text = "Last row",
                        modifier = with(robot) { Modifier
                            .testTag("list-row")
                            .hostFocusRequester(rowFocus) }
                            .focusable(),
                    )
                    MiniPlayer(
                        state = PlayerState(isPlaying = false),
                        episode = episode(),
                        podcastTitle = "Show",
                        modifier = with(robot) { Modifier.hostFocusChanges { miniPlayerHasFocus = it.hasFocus } },
                    )
                }
            }
        }
        robot.requestFocusFromIdle(rowFocus)
        robot.waitForIdle()

        robot.pressDirectionDown()
        robot.waitForIdle()

        robot.runOnIdle {
            assertFalse("the mini-player must not take focus", miniPlayerHasFocus)
        }
    }

    @Test
    fun miniPlayerStillRendersTitleShowAndProgress() {
        robot.setContent {
            MaterialTheme {
                MiniPlayer(
                    state = PlayerState(isPlaying = false, positionMs = 30_000, durationMs = 60_000),
                    episode = episode(),
                    podcastTitle = "Show",
                )
            }
        }

        robot.assertTextDisplayed("Episode")
        robot.assertTextDisplayed("Show")
        robot.assertProgressBarExists(0.5f, 0f..1f)
    }
}
