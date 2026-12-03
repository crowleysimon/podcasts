package com.crowleysimon.podcasts.playback

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.core.net.toUri
import androidx.media3.common.MediaMetadata
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.QueueListItem
import java.io.File

object PlaybackMediaItems {
    fun forEntry(entry: QueueListItem): MediaItem {
        val uri = if (entry.downloadState == DownloadState.DOWNLOADED.name && entry.downloadPath != null) {
            Uri.fromFile(File(entry.downloadPath))
        } else {
            entry.audioUrl.toUri()
        }
        return MediaItem.Builder()
            .setMediaId(entry.episodeId)
            .setUri(uri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(entry.episodeTitle)
                    .setArtist(entry.podcastTitle)
                    .setArtworkUri(entry.imageUrl?.let(Uri::parse))
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .build(),
            )
            .build()
    }
}
