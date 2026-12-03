package com.crowleysimon.podcasts

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.ui.components.MiniPlayer
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MiniPlayerGlyphTest {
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

    private fun setMiniPlayer(isPlaying: Boolean) {
        composeRule.setContent {
            MaterialTheme {
                MiniPlayer(
                    state = PlayerState(isPlaying = isPlaying),
                    episode = episode(),
                    podcastTitle = "Show",
                )
            }
        }
    }

    @Test
    fun playingShowsThePauseGlyph() {
        setMiniPlayer(isPlaying = true)

        composeRule.onNodeWithContentDescription("Pause").assertIsDisplayed()
    }

    @Test
    fun pausedShowsThePlayGlyph() {
        setMiniPlayer(isPlaying = false)

        composeRule.onNodeWithContentDescription("Play").assertIsDisplayed()
    }
}
