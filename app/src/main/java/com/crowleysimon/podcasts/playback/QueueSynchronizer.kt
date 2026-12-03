package com.crowleysimon.podcasts.playback

import androidx.media3.common.MediaItem
import com.crowleysimon.podcasts.data.QueueListItem

class QueueSynchronizer(
    private val playlist: QueuePlaylist,
    private val mediaItemFor: (QueueListItem) -> MediaItem,
) {
    fun sync(
        desired: List<QueueListItem>,
        currentPositionMs: Long,
        startEpisodeId: String? = null,
        startPositionMs: Long? = null,
    ) {
        val desiredIds = desired.map { it.episodeId }
        val currentIds = playlist.currentIds()
        val startIndex = startEpisodeId?.let(desiredIds::indexOf)?.takeIf { it >= 0 }
        val startPosition = startPositionMs
            ?: startIndex?.let { resumePositionMs(desired[it]) }
            ?: 0L

        if (desiredIds == currentIds) {
            if (startIndex != null) {
                playlist.seekTo(startIndex, startPosition)
                return
            }
            rebuildCurrentItemIfUriChanged(desired, currentPositionMs)
            return
        }

        if (startIndex != null) {
            playlist.setItems(desired.map(mediaItemFor), startIndex, startPosition)
            return
        }

        val currentId = currentIds.getOrNull(playlist.currentIndex())
        val desiredCurrentIndex = desiredIds.indexOf(currentId)
        val prefixUnchanged = currentId != null &&
            desiredCurrentIndex == playlist.currentIndex() &&
            desiredIds.take(desiredCurrentIndex) == currentIds.take(playlist.currentIndex())

        if (prefixUnchanged) {
            syncTail(desired)
        } else {
            rebuild(desired, currentId, playlist.currentIndex(), currentPositionMs)
        }
    }

    // A download completing (or being removed) changes the current entry's URI between
    // the stream and the local file. Rebuild at the current position so playback moves
    // to the other source without restarting.
    private fun rebuildCurrentItemIfUriChanged(
        desired: List<QueueListItem>,
        currentPositionMs: Long,
    ) {
        val currentIndex = playlist.currentIndex()
        val desiredItem = desired.getOrNull(currentIndex) ?: return
        val playingUri = playlist.currentMediaItem()?.localConfiguration?.uri
        val desiredUri = mediaItemFor(desiredItem).localConfiguration?.uri
        if (desiredUri == null || desiredUri == playingUri) return
        playlist.setItems(desired.map(mediaItemFor), currentIndex, currentPositionMs)
    }

    private fun syncTail(desired: List<QueueListItem>) {
        val currentIndex = playlist.currentIndex()
        val desiredTail = desired.drop(currentIndex + 1).map { it.episodeId }
        val currentTail = playlist.currentIds().drop(currentIndex + 1)
        if (desiredTail == currentTail) return
        while (playlist.currentIds().size > currentIndex + 1) {
            playlist.removeLast()
        }
        val tail = desired.drop(currentIndex + 1)
        if (tail.isNotEmpty()) {
            playlist.addItems(tail.map(mediaItemFor))
        }
    }

    private fun rebuild(
        desired: List<QueueListItem>,
        currentId: String?,
        oldIndex: Int,
        currentPositionMs: Long,
    ) {
        if (desired.isEmpty()) {
            playlist.setItems(emptyList(), 0, 0)
            return
        }
        val desiredIndex = desired.indexOfFirst { it.episodeId == currentId }
        if (desiredIndex >= 0) {
            playlist.setItems(desired.map(mediaItemFor), desiredIndex, currentPositionMs)
            return
        }
        val fallbackIndex = oldIndex.coerceIn(0, desired.lastIndex)
        playlist.setItems(
            desired.map(mediaItemFor),
            fallbackIndex,
            resumePositionMs(desired[fallbackIndex]),
        )
    }

    private fun resumePositionMs(entry: QueueListItem): Long =
        PlaybackRules.resumePositionMs(
            positionMs = entry.playbackPositionMs,
            durationMs = (entry.durationSeconds ?: 0) * 1000,
        )
}
