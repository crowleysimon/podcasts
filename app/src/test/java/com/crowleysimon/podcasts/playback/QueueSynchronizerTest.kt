package com.crowleysimon.podcasts.playback

import androidx.media3.common.MediaItem
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.QueueListItem
import android.net.Uri
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class QueueSynchronizerTest {
    private class FakePlaylist : QueuePlaylist {
        val items = mutableListOf<MediaItem>()
        var index = 0
        var setCount = 0
        var lastStartIndex = -1
        var lastStartPosition = -1L
        var seekCount = 0
        var lastSeekIndex = -1
        var lastSeekPosition = -1L

        override fun currentIds(): List<String> = items.map { it.mediaId }
        override fun currentIndex(): Int = index
        override fun currentMediaItem(): MediaItem? = items.getOrNull(index)
        override fun setItems(items: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
            this.items.clear()
            this.items += items
            index = startIndex
            setCount++
            lastStartIndex = startIndex
            lastStartPosition = startPositionMs
        }

        override fun addItems(items: List<MediaItem>) {
            this.items += items
        }

        override fun removeLast() {
            if (items.isNotEmpty()) items.removeAt(items.lastIndex)
        }

        override fun seekTo(index: Int, positionMs: Long) {
            this.index = index
            seekCount++
            lastSeekIndex = index
            lastSeekPosition = positionMs
        }
    }

    private fun entry(id: String, positionMs: Long = 0, duration: Long? = 600) = QueueListItem(
        queueId = "q-$id",
        position = 0,
        addedAt = 0,
        episodeId = id,
        episodeTitle = id,
        podcastId = "p",
        podcastTitle = "P",
        imageUrl = null,
        audioUrl = "https://example.com/$id.mp3",
        durationSeconds = duration,
        playbackPositionMs = positionMs,
        played = false,
        downloadState = "NONE",
        downloadPath = null,
    )

    private fun item(id: String, uri: String = "https://example.com/$id.mp3") = MediaItem.Builder()
        .setMediaId(id)
        .setUri(uri)
        .build()

    private fun synchronizer(playlist: FakePlaylist) = QueueSynchronizer(playlist) { entry ->
        val uri = if (entry.downloadState == DownloadState.DOWNLOADED.name && entry.downloadPath != null) {
            Uri.fromFile(File(entry.downloadPath))
        } else {
            Uri.parse(entry.audioUrl)
        }
        MediaItem.Builder().setMediaId(entry.episodeId).setUri(uri).build()
    }

    @Test
    fun `identical queues are a no-op`() {
        val playlist = FakePlaylist().apply {
            items += item("a")
            items += item("b")
        }

        synchronizer(playlist).sync(listOf(entry("a"), entry("b")), currentPositionMs = 0)

        assertEquals(0, playlist.setCount)
        assertEquals(listOf("a", "b"), playlist.currentIds())
    }

    @Test
    fun `tail changes stay on the tail`() {
        val playlist = FakePlaylist().apply {
            items += item("a")
            items += item("b")
        }

        synchronizer(playlist).sync(listOf(entry("a"), entry("b"), entry("c")), currentPositionMs = 0)

        assertEquals(0, playlist.setCount)
        assertEquals(listOf("a", "b", "c"), playlist.currentIds())
    }

    @Test
    fun `removing a middle tail item keeps the current item`() {
        val playlist = FakePlaylist().apply {
            items += item("a")
            items += item("b")
            items += item("c")
        }

        synchronizer(playlist).sync(listOf(entry("a"), entry("c")), currentPositionMs = 0)

        assertEquals(0, playlist.setCount)
        assertEquals(listOf("a", "c"), playlist.currentIds())
        assertEquals(0, playlist.index)
    }

    @Test
    fun `a new head rebuilds at the current item and keeps its position`() {
        val playlist = FakePlaylist().apply {
            items += item("a")
            items += item("b")
        }

        synchronizer(playlist).sync(listOf(entry("c"), entry("a"), entry("b")), currentPositionMs = 42_000)

        assertEquals(1, playlist.setCount)
        assertEquals(listOf("c", "a", "b"), playlist.currentIds())
        assertEquals(1, playlist.lastStartIndex)
        assertEquals(42_000L, playlist.lastStartPosition)
    }

    @Test
    fun `removing the current item falls back to the item that took its place`() {
        val playlist = FakePlaylist().apply {
            items += item("a")
            items += item("b")
            items += item("c")
            index = 1
        }

        synchronizer(playlist).sync(listOf(entry("a"), entry("c")), currentPositionMs = 5_000)

        assertEquals(1, playlist.setCount)
        assertEquals(listOf("a", "c"), playlist.currentIds())
        assertEquals(1, playlist.lastStartIndex)
        assertEquals(0L, playlist.lastStartPosition)
    }

    @Test
    fun `a new head uses the episode resume position`() {
        val playlist = FakePlaylist()

        synchronizer(playlist).sync(listOf(entry("a", positionMs = 120_000)), currentPositionMs = 0)

        assertEquals(1, playlist.setCount)
        assertEquals(120_000L, playlist.lastStartPosition)
    }

    @Test
    fun `starting a non-current episode rebuilds the timeline at it`() {
        val playlist = FakePlaylist().apply {
            items += item("a")
            items += item("b")
            index = 1
        }

        synchronizer(playlist).sync(
            listOf(entry("c"), entry("a"), entry("b")),
            currentPositionMs = 30_000,
            startEpisodeId = "c",
        )

        assertEquals(1, playlist.setCount)
        assertEquals(0, playlist.lastStartIndex)
        assertEquals(0L, playlist.lastStartPosition)
        assertEquals("c", playlist.currentIds()[playlist.index])
    }

    @Test
    fun `starting an episode already in the timeline seeks to its resume position`() {
        val playlist = FakePlaylist().apply {
            items += item("a")
            items += item("b")
            index = 1
        }

        synchronizer(playlist).sync(
            listOf(entry("a", positionMs = 120_000), entry("b")),
            currentPositionMs = 30_000,
            startEpisodeId = "a",
        )

        assertEquals(0, playlist.setCount)
        assertEquals(1, playlist.seekCount)
        assertEquals(0, playlist.lastSeekIndex)
        assertEquals(120_000L, playlist.lastSeekPosition)
        assertEquals("a", playlist.currentIds()[playlist.index])
    }

    @Test
    fun `starting an episode already in the timeline seeks to the requested position`() {
        val playlist = FakePlaylist().apply {
            items += item("a")
            items += item("b")
            index = 1
        }

        synchronizer(playlist).sync(
            listOf(entry("a", positionMs = 120_000), entry("b")),
            currentPositionMs = 30_000,
            startEpisodeId = "a",
            startPositionMs = 300_000,
        )

        assertEquals(0, playlist.setCount)
        assertEquals(1, playlist.seekCount)
        assertEquals(0, playlist.lastSeekIndex)
        assertEquals(300_000L, playlist.lastSeekPosition)
        assertEquals("a", playlist.currentIds()[playlist.index])
    }

    @Test
    fun `starting a non-current episode rebuilds the timeline at the requested position`() {
        val playlist = FakePlaylist().apply {
            items += item("a")
            items += item("b")
            index = 1
        }

        synchronizer(playlist).sync(
            listOf(entry("c", positionMs = 120_000), entry("a"), entry("b")),
            currentPositionMs = 30_000,
            startEpisodeId = "c",
            startPositionMs = 300_000,
        )

        assertEquals(1, playlist.setCount)
        assertEquals(0, playlist.lastStartIndex)
        assertEquals(300_000L, playlist.lastStartPosition)
        assertEquals("c", playlist.currentIds()[playlist.index])
    }

    @Test
    fun `a completed download rebuilds the current item from the file`() {
        val playlist = FakePlaylist().apply {
            items += item("a")
            items += item("b")
        }
        val downloaded = entry("a").copy(
            downloadState = DownloadState.DOWNLOADED.name,
            downloadPath = "/tmp/a.mp3",
        )

        synchronizer(playlist).sync(listOf(downloaded, entry("b")), currentPositionMs = 42_000)

        assertEquals(1, playlist.setCount)
        assertEquals(0, playlist.lastStartIndex)
        assertEquals(42_000L, playlist.lastStartPosition)
        assertEquals(Uri.fromFile(File("/tmp/a.mp3")), playlist.items[0].localConfiguration?.uri)
    }

    @Test
    fun `an unchanged current uri is a no-op`() {
        val playlist = FakePlaylist().apply {
            items += item("a")
        }

        synchronizer(playlist).sync(listOf(entry("a")), currentPositionMs = 5_000)

        assertEquals(0, playlist.setCount)
    }

    @Test
    fun `deleting the download rebuilds the current item from the stream`() {
        val playlist = FakePlaylist().apply {
            items += item("a", uri = "file:///tmp/a.mp3")
        }

        synchronizer(playlist).sync(listOf(entry("a")), currentPositionMs = 12_000)

        assertEquals(1, playlist.setCount)
        assertEquals("https://example.com/a.mp3", playlist.items[0].localConfiguration?.uri.toString())
    }
}
