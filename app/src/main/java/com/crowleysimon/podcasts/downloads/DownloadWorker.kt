package com.crowleysimon.podcasts.downloads

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.crowleysimon.podcasts.network.FeedUrl
import com.crowleysimon.podcasts.network.NetworkStatus
import com.crowleysimon.podcasts.settings.SettingsStore
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.File
import kotlinx.coroutines.flow.first

@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val downloads: DownloadRepository,
    private val episodes: EpisodeRepository,
    private val downloader: Downloader,
    private val gate: DownloadGate,
    private val notifier: DownloadNotifier,
    private val storage: StorageManager,
    private val settings: SettingsStore,
    private val network: NetworkStatus,
    private val log: DiagnosticLog = DiagnosticLog.NoOp,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val episodeId = inputData.getString(KEY_EPISODE_ID)
        if (episodeId == null) {
            log.warn("download", "Download worker started without an episode id")
            return Result.failure()
        }
        val episode = episodes.getEpisode(episodeId)
        if (episode == null) {
            log.warn("download", "Download skipped: episode $episodeId not found")
            return Result.failure()
        }
        log.info(
            "download",
            "Download started episode=${episode.id} title=${episode.title} url=${episode.audioUrl}",
        )
        if (!FeedUrl.isHttps(episode.audioUrl)) {
            log.warn("download", "Download rejected for ${episode.id}: insecure URL ${episode.audioUrl}")
            downloads.markFailed(episodeId, "Insecure URL")
            return Result.failure()
        }
        if (settings.wifiOnly.first() && !network.isUnmetered()) {
            log.info("download", "Download deferred for ${episode.id}: Wi-Fi only and network is metered")
            downloads.markQueued(episodeId)
            return Result.retry()
        }
        val foreground = inputData.getBoolean(KEY_FOREGROUND, false)
        downloads.markDownloading(episodeId)
        if (foreground) updateForeground()
        val result = gate.withPermit {
            downloader.download(episode) { downloaded, total ->
                downloads.updateProgress(episodeId, downloaded, total)
                if (foreground) updateForeground()
            }
        }
        return when (result) {
            is DownloadResult.Success -> {
                val bytes = File(result.path).length().takeIf { it > 0 } ?: result.bytes
                downloads.markDownloaded(episodeId, result.path, bytes)
                if (foreground) updateForeground()
                storage.enforceCap(settings.storageCapBytes.first())
                log.info("download", "Download finished episode=${episode.id} bytes=$bytes")
                Result.success()
            }

            is DownloadResult.Failure -> {
                val attempts = if (result.retryable) downloads.recordDownloadAttempt(episodeId) else 0
                if (result.retryable && attempts <= MAX_ATTEMPTS) {
                    log.warn(
                        "download",
                        "Download attempt $attempts/$MAX_ATTEMPTS failed for ${episode.id}: ${result.message}",
                    )
                    downloads.markQueued(episodeId)
                    Result.retry()
                } else {
                    log.error(
                        "download",
                        "Download failed for episode ${episode.id} (${episode.title}): ${result.message}",
                    )
                    downloads.markFailed(episodeId, result.message)
                    Result.failure()
                }
            }
        }
    }

    private suspend fun updateForeground() {
        val active = downloads.activeCount()
        if (active > 0) setForeground(notifier.foregroundInfo(active))
    }

    companion object {
        const val KEY_EPISODE_ID = "episodeId"
        const val KEY_FOREGROUND = "foreground"
        const val MAX_ATTEMPTS = 5
    }
}
