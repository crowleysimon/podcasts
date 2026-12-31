package com.crowleysimon.podcasts.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class DownloadRepository @Inject constructor(
    private val dao: PodcastDao,
    private val clock: Clock,
    @ApplicationContext private val context: Context,
) {
    fun observeFailed(): Flow<List<EpisodeListItem>> =
        dao.observeDownloadsByState(DownloadState.FAILED.name)

    fun observeQueued(): Flow<List<EpisodeListItem>> =
        dao.observeDownloadsByState(DownloadState.QUEUED.name)

    fun observeDownloading(): Flow<List<EpisodeListItem>> =
        dao.observeDownloadsByState(DownloadState.DOWNLOADING.name)

    fun observeDownloaded(): Flow<List<EpisodeListItem>> =
        dao.observeDownloadsByState(DownloadState.DOWNLOADED.name)

    suspend fun getEpisode(id: String): EpisodeEntity? = dao.getEpisode(id)

    suspend fun totalDownloadedBytes(): Long = dao.totalDownloadedBytes()

    suspend fun activeCount(): Int = dao.activeDownloadCount()

    suspend fun activeDownloads(): List<EpisodeEntity> = dao.activeDownloads()

    suspend fun activeDownloadIds(): List<String> = dao.activeDownloadIds()

    suspend fun playedDownloadsOldestFirst(): List<EpisodeEntity> = dao.playedDownloadsOldestFirst()

    suspend fun downloadedEpisodes(): List<EpisodeEntity> = dao.downloadedEpisodes()

    suspend fun markQueued(id: String) =
        dao.setDownloadState(id, DownloadState.QUEUED.name, null, clock.millis())

    suspend fun markDownloading(id: String) =
        dao.setDownloadState(id, DownloadState.DOWNLOADING.name, null, clock.millis())

    suspend fun markFailed(id: String, message: String) =
        dao.setDownloadState(id, DownloadState.FAILED.name, message, clock.millis())

    suspend fun recordDownloadAttempt(id: String): Int =
        dao.recordDownloadAttempt(id, clock.millis())

    suspend fun resetDownloadAttempts(id: String) =
        dao.resetDownloadAttempts(id, clock.millis())

    suspend fun markDownloaded(id: String, path: String, bytes: Long) =
        dao.setDownloaded(id, path, bytes, clock.millis())

    suspend fun updateProgress(id: String, downloaded: Long, total: Long?) =
        dao.setDownloadProgress(id, downloaded, total, clock.millis())

    suspend fun reset(id: String) {
        dao.getEpisode(id)?.downloadPath?.let { path -> File(path).delete() }
        dao.resetDownload(id, clock.millis())
    }

    suspend fun deletePodcastDownloads(podcastId: String) {
        File(context.filesDir, "downloads/$podcastId").deleteRecursively()
        dao.episodesForPodcast(podcastId)
            .filter { it.downloadState == DownloadState.DOWNLOADED.name }
            .forEach { reset(it.id) }
    }
}
