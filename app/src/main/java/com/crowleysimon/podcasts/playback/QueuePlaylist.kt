package com.crowleysimon.podcasts.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player

interface QueuePlaylist {
    fun currentIds(): List<String>
    fun currentIndex(): Int
    fun currentMediaItem(): MediaItem?
    fun setItems(items: List<MediaItem>, startIndex: Int, startPositionMs: Long)
    fun addItems(items: List<MediaItem>)
    fun removeLast()
    fun seekTo(index: Int, positionMs: Long)
}

class Media3QueuePlaylist(private val player: Player) : QueuePlaylist {
    override fun currentIds(): List<String> =
        (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }

    override fun currentIndex(): Int = player.currentMediaItemIndex

    override fun currentMediaItem(): MediaItem? = player.currentMediaItem

    override fun setItems(items: List<MediaItem>, startIndex: Int, startPositionMs: Long) {
        player.setMediaItems(items, startIndex, startPositionMs)
        player.prepare()
    }

    override fun addItems(items: List<MediaItem>) {
        player.addMediaItems(items)
    }

    override fun removeLast() {
        if (player.mediaItemCount > 0) {
            player.removeMediaItem(player.mediaItemCount - 1)
        }
    }

    override fun seekTo(index: Int, positionMs: Long) {
        player.seekTo(index, positionMs)
    }
}
