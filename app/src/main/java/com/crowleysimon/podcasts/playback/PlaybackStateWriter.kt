package com.crowleysimon.podcasts.playback

import com.crowleysimon.podcasts.data.EpisodeRepository
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackSnapshot(
    val episodeId: String?,
    val positionMs: Long,
    val durationMs: Long,
    val isPlaying: Boolean = false,
)

class PlaybackStateWriter(
    private val episodes: EpisodeRepository,
    private val clock: Clock,
    private val scope: CoroutineScope,
    private val intervalMs: Long = 10_000,
) {
    private var job: Job? = null

    fun start(snapshot: suspend () -> PlaybackSnapshot?) {
        if (job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                delay(intervalMs)
                val current = snapshot() ?: continue
                if (!current.isPlaying) continue
                persist(current)
            }
        }
    }

    suspend fun persist(snapshot: PlaybackSnapshot) {
        val episodeId = snapshot.episodeId ?: return
        if (snapshot.positionMs <= 0) return
        episodes.savePlaybackPosition(episodeId, snapshot.positionMs)
    }

    fun stop() {
        job?.cancel()
        job = null
    }
}
