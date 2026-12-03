package com.crowleysimon.podcasts.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Test

class EpisodeIdsTest {
    @Test
    fun `guid wins over audio url and title`() {
        assertEquals(
            EpisodeIds.forEpisode("pod", "guid-1", "https://example.com/a.mp3", "Title", 1_000),
            EpisodeIds.forEpisode("pod", "guid-1", "https://example.com/b.mp3", "Other", 2_000),
        )
    }

    @Test
    fun `audio url is the second choice`() {
        val fromGuid = EpisodeIds.forEpisode("pod", "guid-1", "https://example.com/a.mp3", "Title", 1_000)
        val fromUrl = EpisodeIds.forEpisode("pod", null, "https://example.com/a.mp3", "Title", 1_000)
        assertNotEquals(fromGuid, fromUrl)
        assertEquals(
            fromUrl,
            EpisodeIds.forEpisode("pod", null, "https://example.com/a.mp3", "Different", 9_000),
        )
    }

    @Test
    fun `title and date fall back to a hash`() {
        assertEquals(
            EpisodeIds.forEpisode("pod", null, null, "Title", 1_000),
            EpisodeIds.forEpisode("pod", null, null, "Title", 1_000),
        )
        assertNotEquals(
            EpisodeIds.forEpisode("pod", null, null, "Title", 1_000),
            EpisodeIds.forEpisode("pod", null, null, "Title", 2_000),
        )
    }

    @Test
    fun `ids are filesystem safe`() {
        val id = EpisodeIds.forEpisode(
            "pod",
            null,
            "https://example.com/audio/file.mp3?token=abc",
            "Title",
            null,
        )
        assertFalse(id.contains('/'))
        assertFalse(id.contains('?'))
        assertFalse(id.contains(':'))
    }
}
