package com.crowleysimon.podcasts.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "podcasts",
    indices = [Index(value = ["feedUrl"], unique = true), Index("deletedAt")],
)
data class PodcastEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String?,
    val descriptionHtml: String?,
    val imageUrl: String?,
    val feedUrl: String,
    val siteUrl: String?,
    val lastFetchedAt: Long?,
    val lastResult: String?,
    val etag: String?,
    val lastModified: String?,
    val errorMessage: String?,
    val autoDownload: Boolean = false,
    val autoDownloadCount: Int = 3,
    val notifyNewEpisodes: Boolean = true,
    val skipFirstMs: Long = 0,
    val skipLastMs: Long = 0,
    val createdAt: Long,
    val updatedAt: Long,
    val deletedAt: Long? = null,
)
