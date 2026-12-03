package com.crowleysimon.podcasts.ui.screens.show

import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeListItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShowRowsTest {
    private fun item(id: String) = EpisodeListItem(
        episode = EpisodeEntity(
            id = id,
            podcastId = "p1",
            guid = id,
            title = "Episode $id",
            descriptionHtml = null,
            link = null,
            audioUrl = "https://example.com/$id.mp3",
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
            downloadState = DownloadState.NONE.name,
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
    fun `an error banner leads the episode rows`() {
        val rows = showRows("HTTP 500", listOf(item("e1"), item("e2")))

        assertEquals(ShowRow.Banner, rows.first())
        assertEquals(
            listOf("e1", "e2"),
            rows.filterIsInstance<ShowRow.Episode>().map { it.item.episode.id },
        )
    }

    @Test
    fun `no banner without an error message`() {
        val rows = showRows(null, listOf(item("e1")))

        assertTrue(rows.none { it is ShowRow.Banner })
        assertEquals(listOf("e1"), rows.filterIsInstance<ShowRow.Episode>().map { it.item.episode.id })
    }
}
