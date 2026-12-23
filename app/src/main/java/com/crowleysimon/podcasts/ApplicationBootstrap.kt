package com.crowleysimon.podcasts

import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.crowleysimon.podcasts.downloads.DownloadReconciler
import com.crowleysimon.podcasts.work.RefreshCoordinator
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Background bootstrap with no dependency on playback UI or PlaybackService. */
@Singleton
class ApplicationBootstrap @Inject constructor(
    private val scope: CoroutineScope,
    private val downloads: DownloadReconciler,
    private val refresh: RefreshCoordinator,
    private val log: DiagnosticLog,
) {
    private val started = AtomicBoolean(false)

    fun start() {
        if (!started.compareAndSet(false, true)) return
        refresh.onApplicationCreate()
        scope.launch {
            try {
                downloads.reconcileAndEnforceCap()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                // Recovery is retried on the next process start. In particular,
                // do not clean files when WorkManager could not be queried.
                log.error("download", "Download recovery failed", throwable)
            }
        }
    }
}
