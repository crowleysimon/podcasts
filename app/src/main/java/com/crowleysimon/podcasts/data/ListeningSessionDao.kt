package com.crowleysimon.podcasts.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class ListeningTotals(
    val listenedMs: Long,
    val speedSavedMs: Long,
    val silenceSavedMs: Long,
    val skipSavedMs: Long,
    val finishedEpisodes: Int,
    val trackingSince: Long?,
)

@Dao
interface ListeningSessionDao {
    @Insert
    suspend fun insert(session: ListeningSessionEntity)

    @Query("SELECT * FROM listening_sessions ORDER BY startedAt")
    suspend fun sessions(): List<ListeningSessionEntity>

    @Query(
        """
        SELECT
            COALESCE(SUM(wallMs), 0) AS listenedMs,
            COALESCE(SUM(
                CASE WHEN (contentMs - silenceMs) > wallMs
                    THEN (contentMs - silenceMs) - wallMs
                    ELSE 0 END
            ), 0) AS speedSavedMs,
            COALESCE(SUM(silenceMs), 0) AS silenceSavedMs,
            COALESCE(SUM(introSkippedMs + outroSkippedMs), 0) AS skipSavedMs,
            COUNT(DISTINCT CASE WHEN completed = 1 THEN episodeId END) AS finishedEpisodes,
            MIN(startedAt) AS trackingSince
        FROM listening_sessions
        """,
    )
    fun observeTotals(): Flow<ListeningTotals>
}
