package com.crowleysimon.podcasts.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import com.crowleysimon.podcasts.playback.library.PodcastLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackServiceRoutingTest {
    @Test
    fun `a valid start index selects that episode`() {
        val items = listOf(episodeItem("first"), episodeItem("second"))

        assertEquals("second", episodeIdToStart(items, 1))
    }

    @Test
    fun `an unset start index selects the first episode item`() {
        val items = listOf(podcastItem("show"), episodeItem("first"), episodeItem("second"))

        assertEquals("first", episodeIdToStart(items, C.INDEX_UNSET))
    }

    @Test
    fun `an out of range start index selects the first episode item`() {
        val items = listOf(podcastItem("show"), episodeItem("only"))

        assertEquals("only", episodeIdToStart(items, 5))
    }

    @Test
    fun `a non-episode item at the start index falls back to the first episode`() {
        val items = listOf(podcastItem("show"), episodeItem("first"))

        assertEquals("first", episodeIdToStart(items, 0))
    }

    @Test
    fun `an unset start index without episode items selects nothing`() {
        val items = listOf(podcastItem("show"), podcastItem("other"))

        assertNull(episodeIdToStart(items, C.INDEX_UNSET))
    }

    @Test
    fun `an empty selection selects nothing`() {
        assertNull(episodeIdToStart(emptyList(), C.INDEX_UNSET))
    }

    private fun episodeItem(id: String): MediaItem =
        MediaItem.Builder().setMediaId(PodcastLibrary.episodeItemId(id)).build()

    private fun podcastItem(id: String): MediaItem =
        MediaItem.Builder().setMediaId(PodcastLibrary.podcastItemId(id)).build()
}
