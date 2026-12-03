package com.crowleysimon.podcasts.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Singleton
open class PlaybackConnection @Inject constructor(
    @ApplicationContext private val context: Context,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(PlayerState.Empty)
    open val state: StateFlow<PlayerState> = _state

    private var controller: MediaController? = null
    private var future: ListenableFuture<MediaController>? = null
    private var connectJob: Job? = null
    private var retries = 0
    private var ticker: Job? = null
    private var sleepRemainingMs: Long? = null
    private var sleepEndOfEpisode: Boolean = false
    private var sleepPreset: SleepTimerPreset = SleepTimerPreset.OFF

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refreshState()
        }
    }

    private val listener = object : MediaController.Listener {
        override fun onCustomCommand(
            controller: MediaController,
            command: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (command.customAction == SleepTimer.ACTION_SLEEP_TIMER_STATE) {
                sleepRemainingMs = args.getLong(SleepTimer.KEY_SLEEP_REMAINING_MS).takeIf { it > 0 }
                sleepEndOfEpisode = args.getBoolean(SleepTimer.KEY_SLEEP_END_OF_EPISODE, false)
                sleepPreset = SleepTimerPreset.fromName(args.getString(SleepTimer.KEY_SLEEP_PRESET))
                refreshState()
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
        }
    }

    open fun connect() {
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val pending = MediaController.Builder(context, token)
            .setListener(listener)
            .buildAsync()
        future = pending
        connectJob = scope.launch {
            try {
                val controller = pending.await()
                withContext(Dispatchers.Main) { onConnected(controller) }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                if (future !== pending) return@launch
                future = null
                if (retries < MAX_CONNECT_RETRIES) {
                    retries++
                    delay(CONNECT_RETRY_DELAY_MS)
                    connect()
                }
            }
        }
    }

    private fun onConnected(controller: MediaController) {
        retries = 0
        this.controller = controller
        controller.addListener(playerListener)
        startTicker()
        controller.sendCustomCommand(
            SessionCommand(SleepTimer.ACTION_GET_SLEEP_TIMER, Bundle.EMPTY),
            Bundle.EMPTY,
        )
    }

    internal fun startTicker(refresh: suspend () -> Unit = ::refreshState) {
        ticker?.cancel()
        ticker = scope.launch(Dispatchers.Main.immediate) {
            while (isActive) {
                refresh()
                delay(1_000)
            }
        }
    }

    open suspend fun <T> withController(block: suspend (MediaController) -> T): T? {
        val controller = controller ?: return null
        return withContext(Dispatchers.Main) { block(controller) }
    }

    open suspend fun currentMediaItemId(): String? =
        withController { it.currentMediaItem?.mediaId }

    open suspend fun sendCustomCommand(action: String, args: Bundle = Bundle.EMPTY): Boolean =
        withController { controller ->
            controller.sendCustomCommand(SessionCommand(action, Bundle.EMPTY), args)
            true
        } ?: false

    open fun release() {
        ticker?.cancel()
        ticker = null
        connectJob?.cancel()
        connectJob = null
        retries = 0
        future?.let(MediaController::releaseFuture)
        future = null
        controller = null
        _state.value = PlayerState.Empty
    }

    private fun refreshState() {
        val controller = controller ?: return
        _state.value = PlayerState(
            currentEpisodeId = controller.currentMediaItem?.mediaId,
            isPlaying = controller.isPlaying,
            positionMs = controller.currentPosition.coerceAtLeast(0),
            durationMs = controller.duration.coerceAtLeast(0),
            bufferedMs = controller.bufferedPosition.coerceAtLeast(0),
            speed = controller.playbackParameters.speed,
            queueIndex = controller.currentMediaItemIndex,
            sleepTimerRemainingMs = sleepRemainingMs,
            sleepTimerEndOfEpisode = sleepEndOfEpisode,
            sleepTimerPreset = sleepPreset,
        )
    }

    private companion object {
        const val MAX_CONNECT_RETRIES = 3
        const val CONNECT_RETRY_DELAY_MS = 1_000L
    }
}
