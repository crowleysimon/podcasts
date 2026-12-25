package com.crowleysimon.podcasts

import androidx.compose.material3.MaterialTheme
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.ui.components.MiniPlayer
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.MiniPlayerGlyphRobot

@RunWith(RobolectricTestRunner::class)
class MiniPlayerGlyphTest {
    @get:Rule
    val robot = MiniPlayerGlyphRobot()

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
        robot.setContent {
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

        robot.assertDescriptionDisplayed("Pause")
    }

    @Test
    fun pausedShowsThePlayGlyph() {
        setMiniPlayer(isPlaying = false)

        robot.assertDescriptionDisplayed("Play")
    }
}
