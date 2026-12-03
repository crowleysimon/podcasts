package com.crowleysimon.podcasts.playback

import android.os.Bundle
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.settings.SettingsStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull

internal fun seekTarget(positionMs: Long, durationMs: Long, deltaMs: Long): Long {
    val position = positionMs.coerceAtLeast(0)
    return if (durationMs <= 0) {
        (position + deltaMs).coerceAtLeast(0)
    } else {
        (position + deltaMs).coerceIn(0, durationMs)
    }
}

@Singleton
class PlaybackCoordinator @Inject constructor(
    private val connection: PlaybackConnection,
    private val queue: QueueRepository,
    private val episodes: EpisodeRepository,
    private val settings: SettingsStore,
) {
    suspend fun playEpisode(episodeId: String) {
        startEpisode(episodeId, startPositionMs = null)
    }

    private suspend fun startEpisode(episodeId: String, startPositionMs: Long?) {
        if (episodes.playableEpisode(episodeId) == null) return
        queue.playNow(episodeId)
        connection.sendCustomCommand(
            PlaybackService.ACTION_PLAY_EPISODE,
            Bundle().apply {
                putString(PlaybackService.KEY_PLAY_EPISODE_ID, episodeId)
                if (startPositionMs != null) {
                    putLong(PlaybackService.KEY_START_POSITION_MS, startPositionMs)
                }
            },
        )
    }

    suspend fun playNext(episodeId: String) {
        queue.playNext(episodeId, connection.state.value.queueIndex)
    }

    suspend fun addToQueue(episodeId: String) = queue.enqueue(episodeId)

    suspend fun removeFromQueue(episodeId: String) = queue.remove(episodeId)

    suspend fun moveToTop(episodeId: String) = queue.moveToTop(episodeId)

    suspend fun moveInQueue(episodeId: String, delta: Int) {
        if (delta < 0) queue.moveUp(episodeId) else queue.moveDown(episodeId)
    }

    suspend fun jumpTo(episodeId: String) = startEpisode(episodeId, startPositionMs = null)

    suspend fun togglePlayPause() {
        connection.withController { controller ->
            if (controller.isPlaying) controller.pause() else controller.play()
        }
    }

    suspend fun seekBy(deltaMs: Long) {
        connection.withController { controller ->
            controller.seekTo(
                seekTarget(
                    positionMs = controller.currentPosition,
                    durationMs = controller.duration,
                    deltaMs = deltaMs,
                ),
            )
        }
    }

    suspend fun seekToChapter(episodeId: String, startMs: Long) {
        if (connection.currentMediaItemId() == episodeId) {
            connection.withController { controller ->
                controller.seekTo(controller.currentMediaItemIndex, startMs)
            }
        } else {
            startEpisode(episodeId, startPositionMs = startMs)
        }
    }

    suspend fun setSpeed(speed: Float) {
        val episodeId = connection.state.value.currentEpisodeId
        if (episodeId != null) episodes.setSpeedOverride(episodeId, speed)
        connection.withController { it.setPlaybackSpeed(speed) }
    }

    suspend fun resetSpeedToDefault() {
        val episodeId = connection.state.value.currentEpisodeId
        if (episodeId != null) episodes.setSpeedOverride(episodeId, null)
        connection.withController { it.setPlaybackSpeed(settings.defaultSpeed.first()) }
    }

    suspend fun setSleepTimer(preset: SleepTimerPreset) {
        connection.sendCustomCommand(
            SleepTimer.ACTION_SET_SLEEP_TIMER,
            Bundle().apply { putString(SleepTimer.KEY_SLEEP_PRESET, preset.name) },
        )
    }

    suspend fun extendSleepTimer(minutes: Int) {
        connection.sendCustomCommand(
            SleepTimer.ACTION_EXTEND_SLEEP_TIMER,
            Bundle().apply { putInt(SleepTimer.KEY_SLEEP_EXTEND_MINUTES, minutes) },
        )
    }

    suspend fun markPlayed(episodeId: String, played: Boolean) =
        episodes.setPlayed(episodeId, played)

    suspend fun onCallPressed() {
        val state = connection.state.value
        if (state.currentEpisodeId != null) {
            togglePlayPause()
            return
        }
        val resume = episodes.observeContinueListening(1).firstOrNull()?.firstOrNull()
        if (resume != null) {
            playEpisode(resume.episode.id)
            return
        }
        val head = queue.queueEntries().firstOrNull()
        if (head != null) playEpisode(head.episodeId)
    }
}
