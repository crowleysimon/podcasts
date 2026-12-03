package com.crowleysimon.podcasts.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "queue_items",
    foreignKeys = [
        ForeignKey(
            entity = EpisodeEntity::class,
            parentColumns = ["id"],
            childColumns = ["episodeId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["episodeId"], unique = true), Index("position")],
)
data class QueueItemEntity(
    @PrimaryKey val id: String,
    val episodeId: String,
    val position: Int,
    val addedAt: Long,
)
