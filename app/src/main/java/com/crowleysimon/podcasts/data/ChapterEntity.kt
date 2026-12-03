package com.crowleysimon.podcasts.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "chapters",
    foreignKeys = [
        ForeignKey(
            entity = EpisodeEntity::class,
            parentColumns = ["id"],
            childColumns = ["episodeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("episodeId"), Index(value = ["episodeId", "startMs"], unique = true)],
)
data class ChapterEntity(
    @PrimaryKey val id: String,
    val episodeId: String,
    val startMs: Long,
    val title: String,
    val imageUrl: String?,
    val source: String,
    val fetchedAt: Long,
)
