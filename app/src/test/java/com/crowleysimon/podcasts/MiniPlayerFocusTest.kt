package com.crowleysimon.podcasts

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.ui.components.MiniPlayer
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MiniPlayerFocusTest {
    @get:Rule
    val composeRule = createComposeRule()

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
        val rowFocus = FocusRequester()
        var miniPlayerHasFocus = false
        composeRule.setContent {
            MaterialTheme {
                Column {
                    Text(
                        text = "Last row",
                        modifier = Modifier
                            .testTag("list-row")
                            .focusRequester(rowFocus)
                            .focusable(),
                    )
                    MiniPlayer(
                        state = PlayerState(isPlaying = false),
                        episode = episode(),
                        podcastTitle = "Show",
                        modifier = Modifier.onFocusChanged { miniPlayerHasFocus = it.hasFocus },
                    )
                }
            }
        }
        composeRule.runOnIdle { rowFocus.requestFocus() }
        composeRule.waitForIdle()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()

        composeRule.runOnIdle {
            assertFalse("the mini-player must not take focus", miniPlayerHasFocus)
        }
    }

    @Test
    fun miniPlayerStillRendersTitleShowAndProgress() {
        composeRule.setContent {
            MaterialTheme {
                MiniPlayer(
                    state = PlayerState(isPlaying = false, positionMs = 30_000, durationMs = 60_000),
                    episode = episode(),
                    podcastTitle = "Show",
                )
            }
        }

        composeRule.onNodeWithText("Episode").assertIsDisplayed()
        composeRule.onNodeWithText("Show").assertIsDisplayed()
        composeRule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(0.5f, 0f..1f))).assertExists()
    }
}
