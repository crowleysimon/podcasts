package com.crowleysimon.podcasts.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.Executor
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

@Singleton
open class PlaybackConnection @Inject constructor(
    @ApplicationContext private val context: Context,
    private val scope: CoroutineScope,
    private val log: DiagnosticLog = DiagnosticLog.NoOp,
) {
    private var mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate

    internal constructor(
        context: Context,
        scope: CoroutineScope,
        log: DiagnosticLog,
        testDispatcher: CoroutineDispatcher,
    ) : this(context, scope, log) {
        mainDispatcher = testDispatcher
    }

    private val _state = MutableStateFlow(PlayerState.Empty)
    open val state: StateFlow<PlayerState> = _state

    // All mutable controller state below is confined to the main dispatcher.
    private var controller: MediaController? = null
    private var future: ListenableFuture<MediaController>? = null
    private var connectJob: Deferred<MediaController?>? = null
    private var generation = 0L
    private var wantsConnection = false
    private var playbackRequested = false
    private var ticker: Job? = null
    private var sleepRemainingMs: Long? = null
    private var sleepEndOfEpisode: Boolean = false
    private var sleepPreset: SleepTimerPreset = SleepTimerPreset.OFF

    private val playerListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refreshState()
        }

        override fun onPlayerError(error: PlaybackException) {
            log.error(
                "playback",
                "Player error: ${error.errorCodeName} (code=${error.errorCode}) " +
                    "episode=${controller?.currentMediaItem?.mediaId ?: "-"}",
                error,
            )
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            log.info("playback", "Connection playback state=${playbackStateName(playbackState)}")
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val current = controller
            log.info(
                "playback",
                "Connection isPlaying=$isPlaying episode=${current?.currentMediaItem?.mediaId ?: "-"} " +
                    "pos=${current?.currentPosition ?: 0}",
            )
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            log.info("playback", "Connection media item=${mediaItem?.mediaId ?: "-"} reason=$reason")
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

        override fun onDisconnected(controller: MediaController) {
            if (this@PlaybackConnection.controller !== controller) return
            log.info("playback", "Playback service disconnected; clearing controller state")
            clearDisconnectedController(controller)
        }
    }

    init {
        // Player events still update state without a ticker. The one-second position
        // refresh exists only while UI/state observers are present.
        scope.launch(mainDispatcher) {
            _state.subscriptionCount.collect {
                updateTicker()
            }
        }
    }

    protected open fun buildController(): ListenableFuture<MediaController> = try {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        MediaController.Builder(context, token)
            .setListener(listener)
            .buildAsync()
    } catch (throwable: Throwable) {
        // A failed platform bind must feed the same bounded retry path as a failed future.
        Futures.immediateFailedFuture(throwable)
    }

    internal open fun attachConnectionCallback(future: ListenableFuture<MediaController>, requestedGeneration: Long) {
        future.addListener({ handleConnectionResult(future, requestedGeneration) }, context.mainExecutor)
    }

    internal fun handleConnectionResult(pending: ListenableFuture<MediaController>, requestedGeneration: Long) {
        if (future !== pending) return
        runCatching {
            if (generation != requestedGeneration || !wantsConnection) return
            onConnected(pending.get())
            log.info("playback", "Playback service connection ready (generation=$requestedGeneration)")
        }.onFailure { throwable ->
            // An active retry loop consumes this failure and owns its backoff/cleanup.
            // Clearing the future here races with immediate-future completion during startup.
            if (connectJob?.isActive != true && future === pending) future = null
            log.error("playback", "Playback service future completed without a controller", throwable)
        }
    }
    /** Whether playback was explicitly requested before an activity was recreated. */
    val hasPlaybackDemand: Boolean get() = playbackRequested

    /** Requests a connection from UI lifecycle; concurrent callers share one retry cycle. */
    open fun connect() {
        scope.launch {
            ensureConnected()
        }
    }

    open suspend fun ensureConnected(): MediaController? = withContext(mainDispatcher) {
        // Explicit commands are also the demand signal for later activity recreation.
        playbackRequested = true
        controller?.takeIf { controllerIsConnected(it) }?.let { return@withContext it }
        controller?.let { clearDisconnectedController(it) }
        connectJob?.let { return@withContext it.await() }

        wantsConnection = true
        val requestedGeneration = generation
        val job = scope.async(mainDispatcher, start = CoroutineStart.LAZY) {
            connectWithRetries(requestedGeneration)
        }
        connectJob = job
        job.start()
        try {
            job.await()
        } finally {
            if (connectJob === job) connectJob = null
        }
    }

    private suspend fun connectWithRetries(requestedGeneration: Long): MediaController? {
        repeat(MAX_CONNECT_RETRIES) { attemptIndex ->
            if (!wantsConnection || generation != requestedGeneration) return null
            val attempt = attemptIndex + 1
            log.info("playback", "Connecting to playback service (attempt $attempt)")
            val pending = try {
                buildController()
            } catch (throwable: Throwable) {
                log.error(
                    "playback",
                    "Playback service connection failed (attempt $attempt/$MAX_CONNECT_RETRIES)",
                    throwable,
                )
                if (attempt < MAX_CONNECT_RETRIES && wantsConnection) {
                    delay(CONNECT_RETRY_DELAY_MS)
                }
                return@repeat
            }
            future = pending
            attachConnectionCallback(pending, requestedGeneration)
            try {
                val connected = withTimeoutOrNull(CONNECT_ATTEMPT_TIMEOUT_MS) { pending.await() }
                if (connected == null) {
                    if (future !== pending || generation != requestedGeneration) return null
                    future = null
                    releaseControllerFuture(pending)
                    log.error("playback", "Playback service connection timed out (attempt $attempt/$MAX_CONNECT_RETRIES)")
                    if (attempt < MAX_CONNECT_RETRIES && wantsConnection) {
                        delay(CONNECT_RETRY_DELAY_MS)
                    }
                    return@repeat
                }
                if (
                    !wantsConnection ||
                    generation != requestedGeneration ||
                    (future !== pending && controller !== connected)
                ) {
                    releaseController(connected)
                    return null
                }
                if (controller !== connected) onConnected(connected)
                return connected
            } catch (cancellation: CancellationException) {
                if (future === pending) future = null
                releaseControllerFuture(pending)
                throw cancellation
            } catch (throwable: Throwable) {
                if (future !== pending || generation != requestedGeneration) return null
                future = null
                releaseControllerFuture(pending)
                log.error(
                    "playback",
                    "Playback service connection failed (attempt $attempt/$MAX_CONNECT_RETRIES)",
                    throwable,
                )
                if (attempt < MAX_CONNECT_RETRIES && wantsConnection) {
                    delay(CONNECT_RETRY_DELAY_MS)
                }
            }
        }
        if (generation == requestedGeneration) {
            wantsConnection = false
            log.error("playback", "Playback service connection gave up after $MAX_CONNECT_RETRIES attempts")
        }
        return null
    }

    private fun onConnected(connected: MediaController) {
        future = null
        controller = connected
        log.info("playback", "Connected to playback service")
        connected.addListener(playerListener)
        refreshState()
        updateTicker()
        connected.sendCustomCommand(
            SessionCommand(SleepTimer.ACTION_GET_SLEEP_TIMER, Bundle.EMPTY),
            Bundle.EMPTY,
        )
    }

    internal fun startTicker(refresh: suspend () -> Unit = ::refreshState) {
        ticker?.cancel()
        ticker = scope.launch(mainDispatcher) {
            while (true) {
                refresh()
                delay(TICK_MS)
            }
        }
    }

    private fun updateTicker() {
        if (controller != null && _state.subscriptionCount.value > 0) {
            if (ticker?.isActive != true) startTicker()
        } else {
            ticker?.cancel()
            ticker = null
        }
    }

    open suspend fun <T> withController(block: suspend (MediaController) -> T): T? {
        val connected = ensureConnected() ?: return null
        return withContext(mainDispatcher) {
            // A disconnect can occur after ensureConnected resumes but before this
            // block is dispatched. Never hand an old controller to a command.
            if (controller !== connected || !controllerIsConnected(connected)) return@withContext null
            block(connected)
        }
    }

    open suspend fun currentMediaItemId(): String? =
        withController { it.currentMediaItem?.mediaId }

    internal open suspend fun seekToCurrentItem(positionMs: Long): Boolean = withController {
        it.seekTo(it.currentMediaItemIndex, positionMs)
        true
    } ?: false

    open suspend fun sendCustomCommand(action: String, args: Bundle = Bundle.EMPTY): Boolean =
        withController { controller ->
            val result = controller.sendCustomCommand(SessionCommand(action, Bundle.EMPTY), args)
            log.info("playback", "Sent command $action")
            result.addListener(
                {
                    runCatching { result.get() }
                        .onSuccess { sessionResult ->
                            if (sessionResult.resultCode != SessionResult.RESULT_SUCCESS) {
                                log.warn("playback", "Command $action returned code ${sessionResult.resultCode}")
                            }
                        }
                        .onFailure { throwable ->
                            log.error("playback", "Command $action failed", throwable)
                        }
                },
                Executor { it.run() },
            )
            true
        } ?: run {
            log.warn("playback", "Command $action failed: controller not connected after retries")
            false
        }

    internal open fun controllerIsConnected(controller: MediaController): Boolean = controller.isConnected

    open fun release() {
        log.info("playback", "Releasing playback connection")
        wantsConnection = false
        generation++
        ticker?.cancel()
        ticker = null
        connectJob?.cancel()
        connectJob = null
        future?.let(::releaseControllerFuture)
        future = null
        controller?.let(::releaseController)
        controller = null
        resetDerivedState()
    }

    private fun clearDisconnectedController(disconnected: MediaController) {
        wantsConnection = false
        generation++
        ticker?.cancel()
        ticker = null
        future = null
        if (controller === disconnected) controller = null
        releaseController(disconnected)
        resetDerivedState()
    }

    internal open fun releaseControllerFuture(future: ListenableFuture<MediaController>) {
        MediaController.releaseFuture(future)
    }

    internal open fun releaseController(controller: MediaController) {
        controller.removeListener(playerListener)
        controller.release()
    }

    private fun resetDerivedState() {
        sleepRemainingMs = null
        sleepEndOfEpisode = false
        sleepPreset = SleepTimerPreset.OFF
        _state.value = PlayerState.Empty
    }

    private fun refreshState() {
        val current = controller ?: return
        _state.value = PlayerState(
            currentEpisodeId = current.currentMediaItem?.mediaId,
            isPlaying = current.isPlaying,
            positionMs = current.currentPosition.coerceAtLeast(0),
            durationMs = current.duration.coerceAtLeast(0),
            bufferedMs = current.bufferedPosition.coerceAtLeast(0),
            speed = current.playbackParameters.speed,
            queueIndex = current.currentMediaItemIndex,
            sleepTimerRemainingMs = sleepRemainingMs,
            sleepTimerEndOfEpisode = sleepEndOfEpisode,
            sleepTimerPreset = sleepPreset,
        )
    }

    private companion object {
        const val MAX_CONNECT_RETRIES = 3
        const val CONNECT_RETRY_DELAY_MS = 1_000L
        const val CONNECT_ATTEMPT_TIMEOUT_MS = 15_000L
        const val TICK_MS = 1_000L
    }
}
