package com.crowleysimon.podcasts.downloads

import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastEntity
import com.crowleysimon.podcasts.network.NetworkStatus
import com.crowleysimon.podcasts.settings.SettingsStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

@Singleton
class AutoDownloadEnqueuer @Inject constructor(
    private val episodes: EpisodeRepository,
    private val storage: StorageManager,
    private val settings: SettingsStore,
    private val enqueuer: DownloadEnqueuer,
    private val network: NetworkStatus,
) {
    suspend fun enqueue(podcast: PodcastEntity, newEpisodeIds: List<String>) {
        if (!podcast.autoDownload || newEpisodeIds.isEmpty()) return
        if (settings.wifiOnly.first() && !network.isUnmetered()) return
        if (storage.isOverCapWithOnlyUnplayed(settings.storageCapBytes.first())) return
        val candidates = newEpisodeIds
            .mapNotNull { episodes.getEpisode(it) }
            .filter { !it.played && it.downloadState == DownloadState.NONE.name }
            .sortedByDescending { it.publishedAt ?: it.firstSeenAt }
            .take(podcast.autoDownloadCount)
        candidates.forEach { enqueuer.enqueue(it.id, expedited = false) }
    }
}
