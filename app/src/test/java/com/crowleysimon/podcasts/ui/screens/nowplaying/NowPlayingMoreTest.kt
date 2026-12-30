package com.crowleysimon.podcasts.ui.screens.nowplaying

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.podcasts.data.EpisodeEntity
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NowPlayingMoreTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun episode(
        played: Boolean = false,
        link: String? = "https://example.com/page",
    ) = EpisodeEntity(
        id = "e1",
        podcastId = "p1",
        guid = "e1",
        title = "Episode",
        descriptionHtml = null,
        link = link,
        audioUrl = "https://example.com/e1.mp3",
        audioLengthBytes = null,
        audioMimeType = null,
        durationSeconds = 600,
        publishedAt = 1_000,
        imageUrl = null,
        seasonNumber = null,
        episodeNumber = null,
        chaptersUrl = null,
        played = played,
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
    fun `the spec actions are offered and mark played clicks through`() {
        var marked = false
        composeRule.setContent {
            MaterialTheme {
                NowPlayingMoreContent(
                    episode = episode(),
                    onMarkPlayed = { marked = true },
                    onShare = {},
                    onOpenPage = {},
                    onOpenPodcast = {},
                    onClose = {},
                )
            }
        }

        composeRule.onNodeWithText("1 Mark played").assertIsDisplayed()
        composeRule.onNodeWithText("2 Share episode").assertIsDisplayed()
        composeRule.onNodeWithText("3 Open episode page").assertIsDisplayed()

        composeRule.onNodeWithText("1 Mark played").performClick()

        assertTrue(marked)
    }

    @Test
    fun `a played episode offers mark unplayed`() {
        composeRule.setContent {
            MaterialTheme {
                NowPlayingMoreContent(
                    episode = episode(played = true),
                    onMarkPlayed = {},
                    onShare = {},
                    onOpenPage = {},
                    onOpenPodcast = {},
                    onClose = {},
                )
            }
        }

        composeRule.onNodeWithText("1 Mark unplayed").assertIsDisplayed()
    }

    @Test
    fun `the episode page row needs a link`() {
        composeRule.setContent {
            MaterialTheme {
                NowPlayingMoreContent(
                    episode = episode(link = null),
                    onMarkPlayed = {},
                    onShare = {},
                    onOpenPage = {},
                    onOpenPodcast = {},
                    onClose = {},
                )
            }
        }

        composeRule.onNodeWithText("Open episode page", substring = true).assertDoesNotExist()
    }

    @Test
    fun `go to podcast is last and clicks through`() {
        var openedPodcast = false
        composeRule.setContent {
            MaterialTheme {
                NowPlayingMoreContent(
                    episode = episode(),
                    onMarkPlayed = {},
                    onShare = {},
                    onOpenPage = {},
                    onOpenPodcast = { openedPodcast = true },
                    onClose = {},
                )
            }
        }

        composeRule.onNodeWithText("4 Go to podcast").assertIsDisplayed()
        composeRule.onNodeWithText("4 Go to podcast").performClick()

        assertTrue(openedPodcast)
    }
}
