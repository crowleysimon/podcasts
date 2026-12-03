package com.crowleysimon.podcasts.downloads

import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadEnqueuer @Inject constructor(
    private val downloads: DownloadRepository,
    private val scheduler: DownloadScheduler,
) {
    suspend fun enqueue(episodeId: String, expedited: Boolean) {
        val state = downloads.getEpisode(episodeId)?.downloadState
        if (state == DownloadState.QUEUED.name || state == DownloadState.DOWNLOADING.name) return
        downloads.resetDownloadAttempts(episodeId)
        downloads.markQueued(episodeId)
        scheduler.enqueue(episodeId, expedited)
    }

    suspend fun cancel(episodeId: String) {
        scheduler.cancel(episodeId)
        downloads.reset(episodeId)
    }
}
