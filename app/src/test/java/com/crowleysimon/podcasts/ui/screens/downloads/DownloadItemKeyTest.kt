package com.crowleysimon.podcasts.ui.screens.downloads

import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeListItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadItemKeyTest {
    private fun item(id: String) = EpisodeListItem(
        episode = EpisodeEntity(
            id = id,
            podcastId = "p1",
            guid = id,
            title = id,
            descriptionHtml = null,
            link = null,
            audioUrl = "https://example.com/$id.mp3",
            audioLengthBytes = null,
            audioMimeType = null,
            durationSeconds = null,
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
        ),
        podcastTitle = "Show",
        podcastImageUrl = null,
        queued = false,
    )

    @Test
    fun `every download item maps to a unique non-empty string key`() {
        val keys = listOf(
            DownloadItem.Storage,
            DownloadItem.Header("Failed"),
            DownloadItem.Failed(item("e1")),
            DownloadItem.Downloading(item("e1")),
            DownloadItem.Downloaded(item("e1")),
            DownloadItem.RetryAll,
        ).map(::downloadItemKey)

        assertTrue(keys.all { it.isNotEmpty() })
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test
    fun `items from the same group keep distinct keys`() {
        val keys = listOf(
            DownloadItem.Downloaded(item("e1")),
            DownloadItem.Downloaded(item("e2")),
        ).map(::downloadItemKey)

        assertEquals(2, keys.toSet().size)
    }
}
