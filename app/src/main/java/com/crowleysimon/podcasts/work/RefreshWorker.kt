package com.crowleysimon.podcasts.work

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.CancellationException

@HiltWorker
class RefreshWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val coordinator: RefreshCoordinator,
    private val log: DiagnosticLog = DiagnosticLog.NoOp,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        log.info("refresh", "Refresh worker started (attempt=$runAttemptCount)")
        return try {
            val summary = coordinator.refreshAll()
            log.info(
                "refresh",
                "Refresh worker succeeded: ${summary.newEpisodes} new, ${summary.failedPodcasts} failed",
            )
            Result.success()
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            log.error("refresh", "Refresh worker failed", throwable)
            Result.retry()
        }
    }
}
