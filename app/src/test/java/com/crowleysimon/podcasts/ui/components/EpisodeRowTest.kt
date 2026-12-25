package com.crowleysimon.podcasts.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeListItem
import com.crowleysimon.podcasts.testing.installFakeImageLoader
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.EpisodeRowRobot

@RunWith(RobolectricTestRunner::class)
class EpisodeRowTest {
    @get:Rule
    val robot = EpisodeRowRobot()

    @Before
    fun installImages() {
        installFakeImageLoader(ApplicationProvider.getApplicationContext())
    }

    private fun episode(imageUrl: String?) = EpisodeEntity(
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
        imageUrl = imageUrl,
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

    private fun setRow(
        episodeImageUrl: String?,
        podcastImageUrl: String?,
        showArtwork: Boolean = true,
    ) {
        robot.setContent {
            MaterialTheme {
                EpisodeRow(
                    item = EpisodeListItem(
                        episode = episode(episodeImageUrl),
                        podcastTitle = "Show",
                        podcastImageUrl = podcastImageUrl,
                        queued = false,
                    ),
                    focused = false,
                    now = 1_000,
                    showArtwork = showArtwork,
                    onClick = {},
                )
            }
        }
    }

    @Test
    fun `artwork shows the episode image when enabled`() {
        setRow(episodeImageUrl = "https://example.com/e1.jpg", podcastImageUrl = null)

        robot.assertTagDisplayed("episode-artwork", useUnmergedTree = true)
        robot.assertTagAbsent("artwork-placeholder", useUnmergedTree = true)
    }

    @Test
    fun `artwork falls back to the podcast image`() {
        setRow(episodeImageUrl = null, podcastImageUrl = "https://example.com/p1.jpg")

        robot.assertTagDisplayed("episode-artwork", useUnmergedTree = true)
        robot.assertTagAbsent("artwork-placeholder", useUnmergedTree = true)
    }

    @Test
    fun `artwork shows the fallback when no image is available`() {
        setRow(episodeImageUrl = null, podcastImageUrl = null)

        robot.assertTagDisplayed("episode-artwork", useUnmergedTree = true)
        robot.assertTagDisplayed("artwork-placeholder", useUnmergedTree = true)
    }

    @Test
    fun `artwork is hidden when disabled`() {
        setRow(
            episodeImageUrl = "https://example.com/e1.jpg",
            podcastImageUrl = "https://example.com/p1.jpg",
            showArtwork = false,
        )

        robot.assertTagAbsent("episode-artwork", useUnmergedTree = true)
    }
}
