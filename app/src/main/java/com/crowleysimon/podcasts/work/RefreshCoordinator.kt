package com.crowleysimon.podcasts.work

import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.crowleysimon.podcasts.settings.SettingsStore
import java.time.Clock
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Process-wide refresh execution, identity and latest outcome shared by UI and work. */
data class RefreshJobState(
    val jobId: Long? = null,
    val running: Boolean = false,
    val outcome: RefreshSummary? = null,
    val error: String? = null,
)

@Singleton
class RefreshCoordinator @Inject constructor(
    private val refresher: Refresher,
    private val scheduler: RefreshScheduler,
    private val podcasts: PodcastRepository,
    private val settings: SettingsStore,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val log: DiagnosticLog = DiagnosticLog.NoOp,
) {
    private val started = AtomicBoolean(false)
    private val nextJobId = AtomicLong(0)
    private val lock = Any()
    private var runningJob: Deferred<RefreshSummary>? = null
    private val _state = MutableStateFlow(RefreshJobState())
    val state: StateFlow<RefreshJobState> = _state.asStateFlow()

    /** Registers periodic work once per process and performs the former stale-home refresh. */
    fun onApplicationCreate() {
        if (!started.compareAndSet(false, true)) return
        scheduler.schedulePeriodic()
        scope.launch {
            val intervalMs = settings.refreshIntervalMinutes.first() * 60_000L
            val newest = podcasts.observePodcasts().first()
                .maxOfOrNull { it.lastFetchedAt ?: 0L } ?: 0L
            if (newest > 0 && clock.millis() - newest > intervalMs) refreshAll()
        }
    }

    /** Joins an in-flight full refresh instead of queuing another concurrent invocation. */
    suspend fun refreshAll(): RefreshSummary {
        val job = synchronized(lock) {
            runningJob ?: scope.async(start = CoroutineStart.LAZY) {
                val id = nextJobId.incrementAndGet()
                _state.value = RefreshJobState(jobId = id, running = true)
                try {
                    val summary = refresher.refreshAll()
                    _state.value = RefreshJobState(jobId = id, outcome = summary)
                    summary
                } catch (throwable: Throwable) {
                    _state.value = RefreshJobState(
                        jobId = id,
                        error = throwable.message ?: throwable::class.java.simpleName,
                    )
                    throw throwable
                } finally {
                    synchronized(lock) { runningJob = null }
                }
            }.also {
                // Publish before starting: an immediately completing refresher can clear
                // runningJob in finally, and must not then be cached as a completed job.
                runningJob = it
                it.start()
            }
        }
        return job.await()
    }
}
