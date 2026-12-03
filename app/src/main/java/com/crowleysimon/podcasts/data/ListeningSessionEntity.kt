package com.crowleysimon.podcasts.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "listening_sessions",
    indices = [Index("startedAt"), Index("podcastId"), Index("episodeId")],
)
data class ListeningSessionEntity(
    @PrimaryKey val id: String,
    val episodeId: String,
    val podcastId: String,
    val podcastTitle: String?,
    val startedAt: Long,
    val endedAt: Long,
    val wallMs: Long,
    val contentMs: Long,
    val silenceMs: Long,
    val speed: Float,
    val seekForwardMs: Long,
    val seekBackMs: Long,
    val introSkippedMs: Long,
    val outroSkippedMs: Long,
    val completed: Boolean,
)
