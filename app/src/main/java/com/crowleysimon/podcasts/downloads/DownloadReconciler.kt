package com.crowleysimon.podcasts.downloads

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal fun downloadWorkName(episodeId: String): String = "download-$episodeId"

enum class DownloadWorkStatus {
    ENQUEUED,
    RUNNING,
    INACTIVE,
}

interface DownloadWorkInspector {
    suspend fun statusFor(episodeId: String): DownloadWorkStatus
}

@Singleton
class WorkManagerDownloadWorkInspector @Inject constructor(
    @ApplicationContext private val context: Context,
) : DownloadWorkInspector {
    override suspend fun statusFor(episodeId: String): DownloadWorkStatus = withContext(Dispatchers.IO) {
        val work = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(downloadWorkName(episodeId))
            .get(10, TimeUnit.SECONDS)
        when {
            work.any { it.state == WorkInfo.State.RUNNING } -> DownloadWorkStatus.RUNNING
            work.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.BLOCKED } ->
                DownloadWorkStatus.ENQUEUED
            else -> DownloadWorkStatus.INACTIVE
        }
    }
}

/**
 * Reconciles durable download rows with the scheduler before cleaning storage.
 * No work is enqueued here: recovery must never duplicate an existing request.
 */
@Singleton
class DownloadReconciler @Inject constructor(
    private val downloads: DownloadRepository,
    private val work: DownloadWorkInspector,
    private val storage: StorageManager,
    private val settings: SettingsStore,
) {
    private val mutex = Mutex()

    suspend fun reconcileAndEnforceCap() = mutex.withLock {
        val pending = downloads.activeDownloads()
        val liveWorkIds = mutableSetOf<String>()
        // Inspect every row before mutating any of them. A WorkManager query
        // failure therefore cannot turn live downloads into supposedly stale ones.
        val states = pending.associate { episode -> episode.id to work.statusFor(episode.id) }
        pending.forEach { episode ->
            when (states.getValue(episode.id)) {
                DownloadWorkStatus.RUNNING -> {
                    liveWorkIds += episode.id
                    if (episode.downloadState != DownloadState.DOWNLOADING.name) {
                        downloads.markDownloading(episode.id)
                    }
                }
                DownloadWorkStatus.ENQUEUED -> {
                    liveWorkIds += episode.id
                    if (episode.downloadState != DownloadState.QUEUED.name) {
                        downloads.markQueued(episode.id)
                    }
                }
                DownloadWorkStatus.INACTIVE -> downloads.reset(episode.id)
            }
        }
        storage.reconcile(activeWorkIds = liveWorkIds)
        storage.enforceCap(settings.storageCapBytes.first())
    }
}
