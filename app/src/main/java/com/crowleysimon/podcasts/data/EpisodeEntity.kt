package com.crowleysimon.podcasts.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "episodes",
    foreignKeys = [
        ForeignKey(
            entity = PodcastEntity::class,
            parentColumns = ["id"],
            childColumns = ["podcastId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index("podcastId"),
        Index("guid"),
        Index("publishedAt"),
        Index("firstSeenAt"),
        Index("played"),
        Index("lastPlayedAt"),
        Index("downloadState"),
        Index("podcastId", "publishedAt"),
    ],
)
data class EpisodeEntity(
    @PrimaryKey val id: String,
    val podcastId: String,
    val guid: String?,
    val title: String,
    val descriptionHtml: String?,
    val link: String?,
    val audioUrl: String,
    val audioLengthBytes: Long?,
    val audioMimeType: String?,
    val durationSeconds: Long?,
    val publishedAt: Long?,
    val imageUrl: String?,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val chaptersUrl: String?,
    val chaptersFetchedAt: Long? = null,
    val played: Boolean = false,
    val playedAt: Long?,
    val playbackPositionMs: Long = 0,
    val lastPlayedAt: Long?,
    val speedOverride: Float?,
    val downloadState: String = DownloadState.NONE.name,
    val downloadPath: String?,
    val downloadedBytes: Long = 0,
    val downloadTotalBytes: Long?,
    val downloadError: String?,
    val downloadAttempts: Int = 0,
    val firstSeenAt: Long,
    val updatedAt: Long,
)
