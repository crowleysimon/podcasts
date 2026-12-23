package com.crowleysimon.podcasts.playback

import com.crowleysimon.podcasts.data.ListeningSessionEntity
import com.crowleysimon.podcasts.data.ListeningStatsRepository
import java.time.Clock
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class RecorderSnapshot(
    val episodeId: String?,
    val positionMs: Long,
    val durationMs: Long,
    val speed: Float,
    val isPlaying: Boolean,
)

data class SessionIdentity(
    val podcastId: String,
    val podcastTitle: String?,
)

class ListeningSessionRecorder(
    private val stats: ListeningStatsRepository,
    private val clock: Clock,
    private val identity: suspend (String) -> SessionIdentity?,
    private val snapshot: () -> RecorderSnapshot?,
    private val idFactory: () -> String = { UUID.randomUUID().toString() },
    private val intervalMs: Long = TICK_MS,
) {
    private class OpenSession(
        val episodeId: String,
        val podcastId: String,
        val podcastTitle: String?,
        val speed: Float,
        val startedAt: Long,
        var endedAt: Long,
        var lastPositionMs: Long,
        var lastDurationMs: Long,
        var wallMs: Long = 0,
        var contentMs: Long = 0,
        var silenceMs: Long = 0,
        var seekForwardMs: Long = 0,
        var seekBackMs: Long = 0,
        var introSkippedMs: Long = 0,
        var outroSkippedMs: Long = 0,
    )

    private var job: Job? = null
    private val closeMutex = Mutex()
    private var open: OpenSession? = null
    private var lastTickAt: Long = 0
    private var lastPositionMs: Long = 0
    private var ignoreNextDelta = false
    private var skipSilenceEnabled = false
    private var pendingIntroEpisodeId: String? = null
    private var pendingIntroMs: Long = 0

    fun setSkipSilence(enabled: Boolean) {
        skipSilenceEnabled = enabled
    }

    fun noteSeek(deltaMs: Long) {
        if (deltaMs == 0L) return
        val session = open ?: return
        if (deltaMs > 0) session.seekForwardMs += deltaMs else session.seekBackMs -= deltaMs
        ignoreNextDelta = true
    }

    fun noteIntroSkip(episodeId: String, ms: Long) {
        if (ms <= 0) return
        val session = open
        if (session != null && session.episodeId == episodeId) {
            session.introSkippedMs += ms
        } else {
            pendingIntroEpisodeId = episodeId
            pendingIntroMs = ms
        }
    }

    fun noteOutroSkip(episodeId: String, ms: Long) {
        if (ms <= 0) return
        val session = open ?: return
        if (session.episodeId == episodeId) session.outroSkippedMs += ms
    }

    fun start(scope: CoroutineScope) {
        if (job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                delay(intervalMs)
                onTick()
            }
        }
    }

    suspend fun stop() {
        job?.cancel()
        job = null
        closeSession(clock.millis())
    }

    internal suspend fun onTick() {
        val now = clock.millis()
        val current = snapshot()
        val episodeId = current?.episodeId
        if (current == null || episodeId == null) {
            closeSession(now)
            lastTickAt = now
            return
        }
        if (!current.isPlaying) {
            open?.let {
                it.lastPositionMs = current.positionMs
                it.lastDurationMs = current.durationMs
                it.endedAt = now
            }
            closeSession(now)
            lastTickAt = now
            lastPositionMs = current.positionMs
            return
        }
        val session = open
        if (
            session == null ||
            session.episodeId != episodeId ||
            abs(session.speed - current.speed) > SPEED_EPSILON
        ) {
            closeSession(now)
            openSession(current, now)
            lastTickAt = now
            lastPositionMs = current.positionMs
            return
        }
        val elapsed = (now - lastTickAt).coerceAtLeast(0)
        val delta = if (ignoreNextDelta) 0L else current.positionMs - lastPositionMs
        val expected = elapsed.toDouble() * current.speed
        if (delta >= 0 && delta <= expected * 2 + MAX_PLAUSIBLE_SLACK_MS) {
            session.wallMs += elapsed
            session.contentMs += delta
            if (skipSilenceEnabled) {
                val surplus = delta - expected
                if (surplus > SILENCE_FLOOR_MS) session.silenceMs += surplus.toLong()
            }
        }
        ignoreNextDelta = false
        session.lastPositionMs = current.positionMs
        session.lastDurationMs = current.durationMs
        session.endedAt = now
        lastPositionMs = current.positionMs
        lastTickAt = now
    }

    private suspend fun openSession(current: RecorderSnapshot, now: Long) {
        val episodeId = current.episodeId ?: return
        val resolved = identity(episodeId) ?: return
        val session = OpenSession(
            episodeId = episodeId,
            podcastId = resolved.podcastId,
            podcastTitle = resolved.podcastTitle,
            speed = current.speed,
            startedAt = now,
            endedAt = now,
            lastPositionMs = current.positionMs,
            lastDurationMs = current.durationMs,
        )
        if (pendingIntroEpisodeId == episodeId) {
            session.introSkippedMs = pendingIntroMs
        }
        pendingIntroEpisodeId = null
        pendingIntroMs = 0
        open = session
    }

    private suspend fun closeSession(now: Long) {
        closeMutex.withLock {
            val session = open ?: return
            open = null
            if (session.wallMs <= 0) return
            try {
                stats.record(
                    ListeningSessionEntity(
                        id = idFactory(),
                        episodeId = session.episodeId,
                        podcastId = session.podcastId,
                        podcastTitle = session.podcastTitle,
                        startedAt = session.startedAt,
                        endedAt = now.coerceAtLeast(session.startedAt),
                        wallMs = session.wallMs,
                        contentMs = session.contentMs,
                        silenceMs = session.silenceMs,
                        speed = session.speed,
                        seekForwardMs = session.seekForwardMs,
                        seekBackMs = session.seekBackMs,
                        introSkippedMs = session.introSkippedMs,
                        outroSkippedMs = session.outroSkippedMs,
                        completed = PlaybackRules.shouldMarkPlayed(
                            session.lastPositionMs,
                            session.lastDurationMs,
                        ),
                    ),
                )
            } catch (cancellation: CancellationException) {
                // A cancelled caller must not erase the only source for the final flush.
                open = session
                throw cancellation
            }
        }
    }

    companion object {
        const val TICK_MS = 1_000L
        const val SILENCE_FLOOR_MS = 100.0
        const val SPEED_EPSILON = 0.001f
        const val MAX_PLAUSIBLE_SLACK_MS = 1_000.0
    }
}
