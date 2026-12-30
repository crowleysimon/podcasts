package com.crowleysimon.podcasts

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeListItem
import com.crowleysimon.podcasts.ui.components.EpisodeRow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class EpisodeRowTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun episode(
        audioUrl: String,
        positionMs: Long = 0,
        played: Boolean = false,
        durationSeconds: Long? = 600,
        downloadState: String = "NONE",
    ) = EpisodeEntity(
        id = "e1",
        podcastId = "p1",
        guid = "e1",
        title = "Episode",
        descriptionHtml = null,
        link = null,
        audioUrl = audioUrl,
        audioLengthBytes = null,
        audioMimeType = null,
        durationSeconds = durationSeconds,
        publishedAt = 1_000,
        imageUrl = null,
        seasonNumber = null,
        episodeNumber = null,
        chaptersUrl = null,
        played = played,
        playedAt = null,
        playbackPositionMs = positionMs,
        lastPlayedAt = null,
        speedOverride = null,
        downloadState = downloadState,
        downloadPath = null,
        downloadedBytes = 0,
        downloadTotalBytes = null,
        downloadError = null,
        firstSeenAt = 1_000,
        updatedAt = 1_000,
    )

    private fun setRow(
        audioUrl: String,
        positionMs: Long = 0,
        played: Boolean = false,
        durationSeconds: Long? = 600,
        downloadState: String = "NONE",
        queued: Boolean = false,
        isCurrent: Boolean = false,
        isPlaying: Boolean = false,
    ) {
        composeRule.setContent {
            MaterialTheme {
                EpisodeRow(
                    item = EpisodeListItem(
                        episode = episode(audioUrl, positionMs, played, durationSeconds, downloadState),
                        podcastTitle = "Show",
                        podcastImageUrl = null,
                        queued = queued,
                    ),
                    focused = false,
                    now = 1_000,
                    isCurrent = isCurrent,
                    isPlaying = isPlaying,
                    onClick = {},
                )
            }
        }
    }

    @Test
    fun insecureAudioShowsTheInsecureUrlMarker() {
        setRow("http://example.com/e1.mp3")

        composeRule.onNodeWithText("Insecure URL").assertIsDisplayed()
    }

    @Test
    fun secureAudioHasNoInsecureUrlMarker() {
        setRow("https://example.com/e1.mp3")

        composeRule.onNodeWithText("Insecure URL").assertDoesNotExist()
    }

    @Test
    fun inProgressEpisodeShowsTheRemainingTimeAndDuration() {
        setRow("https://example.com/e1.mp3", positionMs = 300_000)

        composeRule.onNodeWithText("5m left", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("10:00", substring = true).assertIsDisplayed()
        val remainingLeft = composeRule
            .onNodeWithText("5m left", substring = true, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
            .left
        val durationLeft = composeRule
            .onNodeWithText("10:00", substring = true, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
            .left
        assertTrue("remaining should render before the duration", remainingLeft < durationLeft)
    }

    @Test
    fun anEpisodeWithUnknownDurationShowsNoRemainingTime() {
        setRow("https://example.com/e1.mp3", positionMs = 300_000, durationSeconds = null)

        composeRule.onNodeWithText("left", substring = true).assertDoesNotExist()
    }

    @Test
    fun anEpisodeWithZeroDurationShowsNoRemainingTime() {
        setRow("https://example.com/e1.mp3", positionMs = 300_000, durationSeconds = 0)

        composeRule.onNodeWithText("left", substring = true).assertDoesNotExist()
    }

    @Test
    fun anUnstartedEpisodeShowsNoRemainingTime() {
        setRow("https://example.com/e1.mp3")

        composeRule.onNodeWithText("left", substring = true).assertDoesNotExist()
    }

    @Test
    fun aPlayedEpisodeShowsNoRemainingTime() {
        setRow("https://example.com/e1.mp3", positionMs = 300_000, played = true)

        composeRule.onNodeWithText("left", substring = true).assertDoesNotExist()
    }

    @Test
    fun aDownloadedEpisodeShowsTheDownloadedBadge() {
        setRow("https://example.com/e1.mp3", downloadState = "DOWNLOADED")

        composeRule.onNodeWithContentDescription("Downloaded").assertIsDisplayed()
    }

    @Test
    fun aDownloadingEpisodeShowsTheDownloadingBadge() {
        setRow("https://example.com/e1.mp3", downloadState = "DOWNLOADING")

        composeRule.onNodeWithContentDescription("Downloading").assertIsDisplayed()
    }

    @Test
    fun aDownloadQueuedEpisodeShowsTheDownloadQueuedBadge() {
        setRow("https://example.com/e1.mp3", downloadState = "QUEUED")

        composeRule.onNodeWithContentDescription("Download queued").assertIsDisplayed()
    }

    @Test
    fun aFailedDownloadShowsTheDownloadFailedBadge() {
        setRow("https://example.com/e1.mp3", downloadState = "FAILED")

        composeRule.onNodeWithContentDescription("Download failed").assertIsDisplayed()
    }

    @Test
    fun aPlayedEpisodeShowsThePlayedBadge() {
        setRow("https://example.com/e1.mp3", played = true)

        composeRule.onNodeWithContentDescription("Played").assertIsDisplayed()
    }

    @Test
    fun aQueuedEpisodeShowsTheQueuedBadge() {
        setRow("https://example.com/e1.mp3", queued = true)

        composeRule.onNodeWithContentDescription("Queued").assertIsDisplayed()
    }

    @Test
    fun aPlayingEpisodeShowsThePlayingBadge() {
        setRow("https://example.com/e1.mp3", isCurrent = true, isPlaying = true)

        composeRule.onNodeWithContentDescription("Playing").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Paused").assertDoesNotExist()
    }

    @Test
    fun aPausedCurrentEpisodeShowsThePausedBadge() {
        setRow("https://example.com/e1.mp3", isCurrent = true, isPlaying = false)

        composeRule.onNodeWithContentDescription("Paused").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Playing").assertDoesNotExist()
    }

    @Test
    fun aNonCurrentEpisodeShowsNoPlayingBadge() {
        setRow("https://example.com/e1.mp3")

        composeRule.onNodeWithContentDescription("Playing").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Paused").assertDoesNotExist()
    }

    @Test
    fun anEpisodeInNoStateShowsNoBadges() {
        setRow("https://example.com/e1.mp3")

        composeRule.onNodeWithContentDescription("Downloaded").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Downloading").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Download queued").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Download failed").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Played").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Queued").assertDoesNotExist()
    }
}
