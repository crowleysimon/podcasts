package com.crowleysimon.podcasts.downloads

import android.content.Context
import com.crowleysimon.podcasts.data.DownloadRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class StorageManager @Inject constructor(
    private val downloads: DownloadRepository,
    @ApplicationContext private val context: Context,
) {
    suspend fun totalBytes(): Long = downloads.totalDownloadedBytes()

    suspend fun isOverCap(capBytes: Long): Boolean = totalBytes() > capBytes

    suspend fun isOverCapWithOnlyUnplayed(capBytes: Long): Boolean {
        val downloaded = downloads.downloadedEpisodes()
        return downloaded.sumOf { it.downloadedBytes } > capBytes && downloaded.none { it.played }
    }

    suspend fun enforceCap(capBytes: Long): Boolean {
        var total = totalBytes()
        if (total <= capBytes) return false
        for (episode in downloads.playedDownloadsOldestFirst()) {
            if (total <= capBytes) break
            downloads.reset(episode.id)
            total -= episode.downloadedBytes
        }
        return totalBytes() > capBytes
    }

    suspend fun autoCleanup(episodeId: String) {
        downloads.reset(episodeId)
    }

    suspend fun reconcile(activeWorkIds: Set<String> = emptySet()) {
        downloads.downloadedEpisodes().forEach { episode ->
            val path = episode.downloadPath
            if (path == null || !File(path).exists()) {
                downloads.reset(episode.id)
            }
        }
        val referenced = downloads.downloadedEpisodes().mapNotNull { it.downloadPath }.toSet()
        val activeIds = activeWorkIds
        val root = File(context.filesDir, "downloads")
        if (!root.exists()) return
        root.walkTopDown()
            .filter { it.isFile && it.absolutePath !in referenced }
            .filter { file -> activeIds.none { id -> file.name.startsWith("$id.") } }
            .forEach { it.delete() }
    }

    suspend fun deletePodcastDownloads(podcastId: String) =
        downloads.deletePodcastDownloads(podcastId)
}
