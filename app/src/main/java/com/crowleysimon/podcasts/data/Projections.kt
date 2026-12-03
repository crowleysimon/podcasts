package com.crowleysimon.podcasts.data

import androidx.room.Embedded

enum class EpisodeFilter(val sqlValue: Int) {
    ALL(0),
    UNPLAYED(1),
    DOWNLOADED(2),
}

data class EpisodeListItem(
    @Embedded val episode: EpisodeEntity,
    val podcastTitle: String,
    val podcastImageUrl: String?,
    val queued: Boolean,
)

data class PodcastWithCounts(
    @Embedded val podcast: PodcastEntity,
    val unplayedCount: Int,
    val downloadedBytes: Long,
)

data class QueueListItem(
    val queueId: String,
    val position: Int,
    val addedAt: Long,
    val episodeId: String,
    val episodeTitle: String,
    val podcastId: String,
    val podcastTitle: String,
    val imageUrl: String?,
    val audioUrl: String,
    val durationSeconds: Long?,
    val playbackPositionMs: Long,
    val played: Boolean,
    val downloadState: String,
    val downloadPath: String?,
)
