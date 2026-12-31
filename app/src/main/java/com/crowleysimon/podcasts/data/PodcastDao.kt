package com.crowleysimon.podcasts.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface PodcastDao {
    @Query("SELECT * FROM podcasts WHERE deletedAt IS NULL ORDER BY title COLLATE NOCASE")
    fun observePodcasts(): Flow<List<PodcastEntity>>

    @Query(
        """
        SELECT p.*,
            (SELECT COUNT(*) FROM episodes e WHERE e.podcastId = p.id AND e.played = 0) AS unplayedCount,
            (SELECT COALESCE(SUM(e.downloadedBytes), 0) FROM episodes e
                WHERE e.podcastId = p.id AND e.downloadState = 'DOWNLOADED') AS downloadedBytes
        FROM podcasts p
        WHERE p.deletedAt IS NULL
        ORDER BY p.title COLLATE NOCASE
        """,
    )
    fun observePodcastsWithCounts(): Flow<List<PodcastWithCounts>>

    @Query("SELECT * FROM podcasts WHERE id = :id AND deletedAt IS NULL")
    fun observePodcast(id: String): Flow<PodcastEntity?>

    @Query("SELECT * FROM podcasts WHERE id = :id")
    suspend fun getPodcast(id: String): PodcastEntity?

    @Query("SELECT * FROM podcasts WHERE feedUrl = :url AND deletedAt IS NULL LIMIT 1")
    suspend fun getPodcastByUrl(url: String): PodcastEntity?

    @Query("SELECT * FROM podcasts WHERE feedUrl = :url AND deletedAt IS NOT NULL LIMIT 1")
    suspend fun getDeletedPodcastByUrl(url: String): PodcastEntity?

    @Query("SELECT * FROM podcasts WHERE deletedAt IS NULL")
    suspend fun activePodcasts(): List<PodcastEntity>

    @Upsert
    suspend fun upsertPodcast(podcast: PodcastEntity)

    @Transaction
    suspend fun applyRefresh(
        podcast: PodcastEntity,
        episodes: List<EpisodeEntity>,
        episodeIdsWithChangedChapters: Set<String>,
    ) {
        episodeIdsWithChangedChapters.forEach { deleteChaptersForEpisode(it) }
        upsertEpisodes(episodes)
        upsertPodcast(podcast)
    }

    @Query("UPDATE podcasts SET deletedAt = :deletedAt, updatedAt = :deletedAt WHERE id = :id")
    suspend fun softDeletePodcast(id: String, deletedAt: Long)

    @Query("UPDATE podcasts SET autoDownload = :enabled, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setAutoDownload(id: String, enabled: Boolean, updatedAt: Long)

    @Query("UPDATE podcasts SET autoDownloadCount = :count, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setAutoDownloadCount(id: String, count: Int, updatedAt: Long)

    @Query("UPDATE podcasts SET notifyNewEpisodes = :enabled, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setNotifyNewEpisodes(id: String, enabled: Boolean, updatedAt: Long)

    @Query("UPDATE podcasts SET skipFirstMs = :ms, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setSkipFirstMs(id: String, ms: Long, updatedAt: Long)

    @Query("UPDATE podcasts SET skipLastMs = :ms, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setSkipLastMs(id: String, ms: Long, updatedAt: Long)

    @Query("DELETE FROM podcasts WHERE deletedAt IS NOT NULL AND deletedAt < :cutoff")
    suspend fun purgeDeletedPodcasts(cutoff: Long)

    @Query("SELECT * FROM episodes WHERE id = :id")
    suspend fun getEpisode(id: String): EpisodeEntity?

    @Query("SELECT * FROM episodes WHERE id = :id")
    fun observeEpisode(id: String): Flow<EpisodeEntity?>

    @Query("SELECT * FROM episodes WHERE podcastId = :podcastId")
    suspend fun episodesForPodcast(podcastId: String): List<EpisodeEntity>

    @Upsert
    suspend fun upsertEpisodes(episodes: List<EpisodeEntity>)

    @Query("UPDATE episodes SET played = :played, playedAt = :playedAt, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setPlayed(id: String, played: Boolean, playedAt: Long?, updatedAt: Long)

    @Query("UPDATE episodes SET played = 1, playedAt = :playedAt, updatedAt = :updatedAt WHERE podcastId = :podcastId")
    suspend fun markAllPlayed(podcastId: String, playedAt: Long, updatedAt: Long)

    @Query(
        """
        UPDATE episodes
        SET playbackPositionMs = :positionMs, lastPlayedAt = :lastPlayedAt, updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun setPlaybackPosition(id: String, positionMs: Long, lastPlayedAt: Long, updatedAt: Long)

    @Query("UPDATE episodes SET speedOverride = :speed, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setSpeedOverride(id: String, speed: Float?, updatedAt: Long)

    @Query(
        """
        SELECT e.*, p.title AS podcastTitle, p.imageUrl AS podcastImageUrl,
            (q.id IS NOT NULL) AS queued
        FROM episodes e
        JOIN podcasts p ON p.id = e.podcastId
        LEFT JOIN queue_items q ON q.episodeId = e.id
        WHERE p.deletedAt IS NULL
          AND e.played = 0
        ORDER BY COALESCE(e.publishedAt, e.firstSeenAt) DESC, e.firstSeenAt DESC
        LIMIT :limit
        """,
    )
    fun observeLatestEpisodes(limit: Int): Flow<List<EpisodeListItem>>

    @Query(
        """
        SELECT e.*, p.title AS podcastTitle, p.imageUrl AS podcastImageUrl,
            (q.id IS NOT NULL) AS queued
        FROM episodes e
        JOIN podcasts p ON p.id = e.podcastId
        LEFT JOIN queue_items q ON q.episodeId = e.id
        WHERE p.deletedAt IS NULL
          AND e.played = 0
          AND e.id IN (
              SELECT ranked.id FROM (
                  SELECT e2.id AS id,
                      ROW_NUMBER() OVER (
                          PARTITION BY e2.podcastId
                          ORDER BY COALESCE(e2.publishedAt, e2.firstSeenAt) DESC,
                              e2.firstSeenAt DESC,
                              e2.id DESC
                      ) AS showRank
                  FROM episodes e2
                  JOIN podcasts p2 ON p2.id = e2.podcastId
                  WHERE p2.deletedAt IS NULL
                    AND e2.played = 0
              ) ranked
              WHERE ranked.showRank <= :perPodcastLimit
          )
        ORDER BY COALESCE(e.publishedAt, e.firstSeenAt) DESC, e.firstSeenAt DESC, e.id DESC
        LIMIT :limit
        """,
    )
    fun observeNewReleases(limit: Int, perPodcastLimit: Int): Flow<List<EpisodeListItem>>

    @Query(
        """
        SELECT e.*, p.title AS podcastTitle, p.imageUrl AS podcastImageUrl,
            (q.id IS NOT NULL) AS queued
        FROM episodes e
        JOIN podcasts p ON p.id = e.podcastId
        LEFT JOIN queue_items q ON q.episodeId = e.id
        WHERE p.deletedAt IS NULL
          AND e.played = 0
          AND e.playbackPositionMs >= 30000
          AND (e.durationSeconds IS NULL OR e.playbackPositionMs < e.durationSeconds * 1000 - 30000)
        ORDER BY e.lastPlayedAt DESC
        LIMIT :limit
        """,
    )
    fun observeContinueListening(limit: Int): Flow<List<EpisodeListItem>>

    @Query(
        """
        SELECT e.*, p.title AS podcastTitle, p.imageUrl AS podcastImageUrl,
            (q.id IS NOT NULL) AS queued
        FROM episodes e
        JOIN podcasts p ON p.id = e.podcastId
        LEFT JOIN queue_items q ON q.episodeId = e.id
        WHERE p.deletedAt IS NULL AND e.id = :episodeId
        """,
    )
    fun observeEpisodeListItem(episodeId: String): Flow<EpisodeListItem?>

    @Query(
        """
        SELECT e.*, p.title AS podcastTitle, p.imageUrl AS podcastImageUrl,
            (q.id IS NOT NULL) AS queued
        FROM episodes e
        JOIN podcasts p ON p.id = e.podcastId
        LEFT JOIN queue_items q ON q.episodeId = e.id
        WHERE p.deletedAt IS NULL
          AND e.podcastId = :podcastId
          AND (:filter = 0 OR (:filter = 1 AND e.played = 0) OR (:filter = 2 AND e.downloadState = 'DOWNLOADED'))
        ORDER BY COALESCE(e.publishedAt, e.firstSeenAt) DESC, e.firstSeenAt DESC
        """,
    )
    fun observeShowEpisodes(podcastId: String, filter: Int): Flow<List<EpisodeListItem>>

    @Query(
        """
        SELECT e.*, p.title AS podcastTitle, p.imageUrl AS podcastImageUrl,
            (q.id IS NOT NULL) AS queued
        FROM episodes e
        JOIN podcasts p ON p.id = e.podcastId
        LEFT JOIN queue_items q ON q.episodeId = e.id
        WHERE p.deletedAt IS NULL AND e.title LIKE '%' || :query || '%' ESCAPE '\'
        ORDER BY COALESCE(e.publishedAt, e.firstSeenAt) DESC
        LIMIT :limit
        """,
    )
    fun searchEpisodes(query: String, limit: Int): Flow<List<EpisodeListItem>>

    @Query(
        """
        SELECT * FROM podcasts
        WHERE deletedAt IS NULL AND title LIKE '%' || :query || '%' ESCAPE '\'
        ORDER BY title COLLATE NOCASE
        LIMIT :limit
        """,
    )
    fun searchPodcasts(query: String, limit: Int): Flow<List<PodcastEntity>>

    @Query("SELECT * FROM queue_items ORDER BY position")
    suspend fun queueItems(): List<QueueItemEntity>

    @Query(
        """
        SELECT q.id AS queueId, q.position AS position, q.addedAt AS addedAt,
            e.id AS episodeId, e.title AS episodeTitle, e.podcastId AS podcastId,
            p.title AS podcastTitle, COALESCE(e.imageUrl, p.imageUrl) AS imageUrl, e.audioUrl AS audioUrl,
            e.durationSeconds AS durationSeconds, e.playbackPositionMs AS playbackPositionMs,
            e.played AS played, e.downloadState AS downloadState, e.downloadPath AS downloadPath
        FROM queue_items q
        JOIN episodes e ON e.id = q.episodeId
        JOIN podcasts p ON p.id = e.podcastId
        ORDER BY q.position
        """,
    )
    fun observeQueueEntries(): Flow<List<QueueListItem>>

    @Query(
        """
        SELECT q.id AS queueId, q.position AS position, q.addedAt AS addedAt,
            e.id AS episodeId, e.title AS episodeTitle, e.podcastId AS podcastId,
            p.title AS podcastTitle, COALESCE(e.imageUrl, p.imageUrl) AS imageUrl, e.audioUrl AS audioUrl,
            e.durationSeconds AS durationSeconds, e.playbackPositionMs AS playbackPositionMs,
            e.played AS played, e.downloadState AS downloadState, e.downloadPath AS downloadPath
        FROM queue_items q
        JOIN episodes e ON e.id = q.episodeId
        JOIN podcasts p ON p.id = e.podcastId
        ORDER BY q.position
        """,
    )
    suspend fun queueEntries(): List<QueueListItem>

    @Query("SELECT COUNT(*) FROM queue_items")
    suspend fun queueCount(): Int

    @Query("SELECT COUNT(*) FROM queue_items WHERE episodeId = :episodeId")
    suspend fun queueCountForEpisode(episodeId: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQueueItems(items: List<QueueItemEntity>)

    @Query("DELETE FROM queue_items")
    suspend fun clearQueueItems()

    @Transaction
    suspend fun replaceQueue(items: List<QueueItemEntity>) {
        clearQueueItems()
        insertQueueItems(items)
    }

    @Query("SELECT * FROM chapters WHERE episodeId = :episodeId ORDER BY startMs")
    fun observeChapters(episodeId: String): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE episodeId = :episodeId ORDER BY startMs")
    suspend fun chaptersForEpisode(episodeId: String): List<ChapterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertChapters(chapters: List<ChapterEntity>)

    @Query("DELETE FROM chapters WHERE episodeId = :episodeId")
    suspend fun deleteChaptersForEpisode(episodeId: String)

    @Query("UPDATE episodes SET chaptersFetchedAt = :fetchedAt WHERE id = :episodeId")
    suspend fun setChaptersFetchedAt(episodeId: String, fetchedAt: Long)

    @Transaction
    suspend fun replaceChapters(episodeId: String, chapters: List<ChapterEntity>, fetchedAt: Long) {
        deleteChaptersForEpisode(episodeId)
        insertChapters(chapters)
        setChaptersFetchedAt(episodeId, fetchedAt)
    }

    @Query(
        """
        SELECT e.id FROM episodes e
        LEFT JOIN chapters c ON c.episodeId = e.id
        WHERE e.chaptersUrl IS NOT NULL
        GROUP BY e.id
        HAVING (
            COUNT(c.id) = 0 AND (e.chaptersFetchedAt IS NULL OR e.chaptersFetchedAt < :staleBefore)
        ) OR (
            COUNT(c.id) > 0 AND MAX(c.fetchedAt) < :staleBefore
        )
        ORDER BY e.firstSeenAt DESC
        LIMIT :limit
        """,
    )
    suspend fun episodesNeedingChapters(staleBefore: Long, limit: Int): List<String>

    @Query("SELECT COALESCE(SUM(downloadedBytes), 0) FROM episodes WHERE downloadState = 'DOWNLOADED'")
    suspend fun totalDownloadedBytes(): Long

    @Query("SELECT * FROM episodes WHERE downloadState = 'DOWNLOADED' AND played = 1 ORDER BY playedAt ASC")
    suspend fun playedDownloadsOldestFirst(): List<EpisodeEntity>

    @Query("SELECT * FROM episodes WHERE downloadState = 'DOWNLOADED'")
    suspend fun downloadedEpisodes(): List<EpisodeEntity>

    @Query("SELECT COUNT(*) FROM episodes WHERE downloadState IN ('QUEUED', 'DOWNLOADING')")
    suspend fun activeDownloadCount(): Int

    @Query("SELECT * FROM episodes WHERE downloadState IN ('QUEUED', 'DOWNLOADING')")
    suspend fun activeDownloads(): List<EpisodeEntity>

    @Query("SELECT id FROM episodes WHERE downloadState IN ('QUEUED', 'DOWNLOADING')")
    suspend fun activeDownloadIds(): List<String>

    @Query("UPDATE episodes SET downloadState = :state, downloadError = :error, updatedAt = :updatedAt WHERE id = :id")
    suspend fun setDownloadState(id: String, state: String, error: String?, updatedAt: Long)

    @Query("UPDATE episodes SET downloadAttempts = downloadAttempts + 1, updatedAt = :updatedAt WHERE id = :id")
    suspend fun incrementDownloadAttempts(id: String, updatedAt: Long)

    @Query("UPDATE episodes SET downloadAttempts = 0, updatedAt = :updatedAt WHERE id = :id")
    suspend fun resetDownloadAttempts(id: String, updatedAt: Long)

    @Transaction
    suspend fun recordDownloadAttempt(id: String, updatedAt: Long): Int {
        incrementDownloadAttempts(id, updatedAt)
        return getEpisode(id)?.downloadAttempts ?: 0
    }

    @Query(
        """
        UPDATE episodes
        SET downloadState = 'DOWNLOADED', downloadPath = :path, downloadedBytes = :bytes,
            downloadTotalBytes = :bytes, downloadError = NULL, downloadAttempts = 0, updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun setDownloaded(id: String, path: String, bytes: Long, updatedAt: Long)

    @Query(
        """
        UPDATE episodes SET downloadedBytes = :downloaded, downloadTotalBytes = :total, updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun setDownloadProgress(id: String, downloaded: Long, total: Long?, updatedAt: Long)

    @Query(
        """
        UPDATE episodes
        SET downloadState = 'NONE', downloadPath = NULL, downloadedBytes = 0,
            downloadTotalBytes = NULL, downloadError = NULL, downloadAttempts = 0, updatedAt = :updatedAt
        WHERE id = :id
        """,
    )
    suspend fun resetDownload(id: String, updatedAt: Long)

    @Query(
        """
        SELECT e.*, p.title AS podcastTitle, p.imageUrl AS podcastImageUrl,
            (q.id IS NOT NULL) AS queued
        FROM episodes e
        JOIN podcasts p ON p.id = e.podcastId
        LEFT JOIN queue_items q ON q.episodeId = e.id
        WHERE p.deletedAt IS NULL AND e.downloadState = :state
        ORDER BY e.updatedAt DESC
        """,
    )
    fun observeDownloadsByState(state: String): Flow<List<EpisodeListItem>>
}
