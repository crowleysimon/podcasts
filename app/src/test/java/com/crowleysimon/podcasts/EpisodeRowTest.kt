package com.crowleysimon.podcasts

import androidx.compose.material3.MaterialTheme
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeListItem
import com.crowleysimon.podcasts.ui.components.EpisodeRow
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.EpisodeRowRobot

@RunWith(RobolectricTestRunner::class)
class EpisodeRowTest {
    @get:Rule
    val robot = EpisodeRowRobot()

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
        robot.setContent {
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

        robot.assertTextDisplayed("Insecure URL")
    }

    @Test
    fun secureAudioHasNoInsecureUrlMarker() {
        setRow("https://example.com/e1.mp3")

        robot.assertTextAbsent("Insecure URL")
    }

    @Test
    fun inProgressEpisodeShowsTheRemainingTimeAndDuration() {
        setRow("https://example.com/e1.mp3", positionMs = 300_000)

        robot.assertTextDisplayed("5m left", substring = true)
        robot.assertTextDisplayed("10:00", substring = true)
        val remainingLeft = robot.textBounds("5m left", substring = true, useUnmergedTree = true).left
        val durationLeft = robot.textBounds("10:00", substring = true, useUnmergedTree = true).left
        assertTrue("remaining should render before the duration", remainingLeft < durationLeft)
    }

    @Test
    fun anEpisodeWithUnknownDurationShowsNoRemainingTime() {
        setRow("https://example.com/e1.mp3", positionMs = 300_000, durationSeconds = null)

        robot.assertTextAbsent("left", substring = true)
    }

    @Test
    fun anEpisodeWithZeroDurationShowsNoRemainingTime() {
        setRow("https://example.com/e1.mp3", positionMs = 300_000, durationSeconds = 0)

        robot.assertTextAbsent("left", substring = true)
    }

    @Test
    fun anUnstartedEpisodeShowsNoRemainingTime() {
        setRow("https://example.com/e1.mp3")

        robot.assertTextAbsent("left", substring = true)
    }

    @Test
    fun aPlayedEpisodeShowsNoRemainingTime() {
        setRow("https://example.com/e1.mp3", positionMs = 300_000, played = true)

        robot.assertTextAbsent("left", substring = true)
    }

    @Test
    fun aDownloadedEpisodeShowsTheDownloadedBadge() {
        setRow("https://example.com/e1.mp3", downloadState = "DOWNLOADED")

        robot.assertDescriptionDisplayed("Downloaded")
    }

    @Test
    fun aDownloadingEpisodeShowsTheDownloadingBadge() {
        setRow("https://example.com/e1.mp3", downloadState = "DOWNLOADING")

        robot.assertDescriptionDisplayed("Downloading")
    }

    @Test
    fun aDownloadQueuedEpisodeShowsTheDownloadQueuedBadge() {
        setRow("https://example.com/e1.mp3", downloadState = "QUEUED")

        robot.assertDescriptionDisplayed("Download queued")
    }

    @Test
    fun aFailedDownloadShowsTheDownloadFailedBadge() {
        setRow("https://example.com/e1.mp3", downloadState = "FAILED")

        robot.assertDescriptionDisplayed("Download failed")
    }

    @Test
    fun aPlayedEpisodeShowsThePlayedBadge() {
        setRow("https://example.com/e1.mp3", played = true)

        robot.assertDescriptionDisplayed("Played")
    }

    @Test
    fun aQueuedEpisodeShowsTheQueuedBadge() {
        setRow("https://example.com/e1.mp3", queued = true)

        robot.assertDescriptionDisplayed("Queued")
    }

    @Test
    fun aPlayingEpisodeShowsThePlayingBadge() {
        setRow("https://example.com/e1.mp3", isCurrent = true, isPlaying = true)

        robot.assertDescriptionDisplayed("Playing")
        robot.assertDescriptionAbsent("Paused")
    }

    @Test
    fun aPausedCurrentEpisodeShowsThePausedBadge() {
        setRow("https://example.com/e1.mp3", isCurrent = true, isPlaying = false)

        robot.assertDescriptionDisplayed("Paused")
        robot.assertDescriptionAbsent("Playing")
    }

    @Test
    fun aNonCurrentEpisodeShowsNoPlayingBadge() {
        setRow("https://example.com/e1.mp3")

        robot.assertDescriptionAbsent("Playing")
        robot.assertDescriptionAbsent("Paused")
    }

    @Test
    fun anEpisodeInNoStateShowsNoBadges() {
        setRow("https://example.com/e1.mp3")

        robot.assertDescriptionAbsent("Downloaded")
        robot.assertDescriptionAbsent("Downloading")
        robot.assertDescriptionAbsent("Download queued")
        robot.assertDescriptionAbsent("Download failed")
        robot.assertDescriptionAbsent("Played")
        robot.assertDescriptionAbsent("Queued")
    }
}
