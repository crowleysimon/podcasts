package com.crowleysimon.podcasts.playback

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.PlaybackLooperProvider
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.MediaItemsWithStartPosition
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.crowleysimon.podcasts.MainActivity
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.data.ChapterRepository
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.ListeningStatsRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.di.TransferClient
import com.crowleysimon.podcasts.network.NetworkStatus
import com.crowleysimon.podcasts.playback.library.LibrarySessionCallback
import com.crowleysimon.podcasts.playback.library.PodcastLibrary
import com.crowleysimon.podcasts.settings.SettingsStore
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import dagger.hilt.android.AndroidEntryPoint
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

internal fun playbackMediaButtonPreferences(backSeconds: Int, forwardSeconds: Int): List<CommandButton> = listOf(
    CommandButton.Builder(skipBackIcon(backSeconds))
        .setPlayerCommand(Player.COMMAND_SEEK_BACK)
        .setDisplayName("Rewind $backSeconds seconds")
        .build(),
    CommandButton.Builder(skipForwardIcon(forwardSeconds))
        .setPlayerCommand(Player.COMMAND_SEEK_FORWARD)
        .setDisplayName("Forward $forwardSeconds seconds")
        .build(),
)

private fun skipBackIcon(seconds: Int): Int = when (seconds) {
    5 -> CommandButton.ICON_SKIP_BACK_5
    10 -> CommandButton.ICON_SKIP_BACK_10
    15 -> CommandButton.ICON_SKIP_BACK_15
    30 -> CommandButton.ICON_SKIP_BACK_30
    else -> CommandButton.ICON_SKIP_BACK
}

private fun skipForwardIcon(seconds: Int): Int = when (seconds) {
    5 -> CommandButton.ICON_SKIP_FORWARD_5
    10 -> CommandButton.ICON_SKIP_FORWARD_10
    15 -> CommandButton.ICON_SKIP_FORWARD_15
    30 -> CommandButton.ICON_SKIP_FORWARD_30
    else -> CommandButton.ICON_SKIP_FORWARD
}

internal fun episodeIdToStart(mediaItems: List<MediaItem>, startIndex: Int): String? =
    mediaItems.getOrNull(startIndex)
        ?.let { PodcastLibrary.episodeIdFromItemId(it.mediaId) }
        ?: mediaItems.firstNotNullOfOrNull { PodcastLibrary.episodeIdFromItemId(it.mediaId) }

@OptIn(UnstableApi::class)
@AndroidEntryPoint
class PlaybackService : MediaLibraryService() {
    @Inject lateinit var queue: QueueRepository
    @Inject lateinit var episodes: EpisodeRepository
    @Inject lateinit var podcasts: PodcastRepository
    @Inject lateinit var chapters: ChapterRepository
    @Inject lateinit var storage: StorageManager
    @Inject lateinit var settings: SettingsStore
    @Inject lateinit var clock: Clock
    @Inject @TransferClient lateinit var client: OkHttpClient
    @Inject lateinit var renderersFactory: PodcastRenderersFactory

    // Restricted to the Media3 library group; injected as a seam so tests can give
    // ExoPlayer a test-owned looper (TestPlaybackLooper).
    @SuppressLint("RestrictedApi")
    @Inject
    lateinit var playbackLooperProvider: PlaybackLooperProvider

    @Inject lateinit var library: PodcastLibrary
    @Inject lateinit var stats: ListeningStatsRepository
    @Inject lateinit var enqueuer: DownloadEnqueuer
    @Inject lateinit var network: NetworkStatus
    @Inject lateinit var log: DiagnosticLog

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val persistenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val finalFlush = FinalPlaybackFlush(persistenceScope)
    private val controllerPolicy by lazy { PlaybackControllerPolicy(packageName) }
    private var player: ExoPlayer? = null
    private var mediaSession: MediaLibrarySession? = null
    private var synchronizer: QueueSynchronizer? = null
    private var sleepTimer: SleepTimer? = null
    private var volumeBoost: VolumeBoostController? = null
    private var stateWriter: PlaybackStateWriter? = null
    private var statsRecorder: ListeningSessionRecorder? = null
    private var policyWatcher: PlaybackPolicyWatcher? = null
    private var smartDownloadJob: Job? = null
    private var currentSkipLastMs = 0L
    private var chapterTargetMs: Long? = null
    private var finishingOutro = false
    private var outroPauseEpisodeId: String? = null
    private var suppressNextSeek = false
    private val smartDownloadRequested = mutableSetOf<String>()
    private var smartDownloadEnabled = false

    @SuppressLint("RestrictedApi") // see playbackLooperProvider
    override fun onCreate() {
        super.onCreate()
        log.info("playback", "PlaybackService created")
        val exoPlayer = ExoPlayer.Builder(this)
            .setPlaybackLooperProvider(playbackLooperProvider)
            .setRenderersFactory(renderersFactory)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(this)
                    .setDataSourceFactory(
                        DefaultDataSource.Factory(this, OkHttpDataSource.Factory(client)),
                    ),
            )
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(30_000)
            .setSeekForwardIncrementMs(30_000)
            .setPauseAtEndOfMediaItems(false)
            .build()
        player = exoPlayer
        volumeBoost = VolumeBoostController()
        stateWriter = PlaybackStateWriter(episodes, clock, serviceScope)
        statsRecorder = ListeningSessionRecorder(
            stats = stats,
            clock = clock,
            identity = { episodeId ->
                episodes.getEpisode(episodeId)?.let { episode ->
                    SessionIdentity(episode.podcastId, podcasts.getPodcast(episode.podcastId)?.title)
                }
            },
            snapshot = {
                val current = exoPlayer.currentMediaItem
                RecorderSnapshot(
                    episodeId = current?.mediaId,
                    positionMs = exoPlayer.currentPosition,
                    durationMs = exoPlayer.duration,
                    speed = exoPlayer.playbackParameters.speed,
                    isPlaying = exoPlayer.isPlaying,
                )
            },
        )
        sleepTimer = SleepTimer(
            scope = serviceScope,
            onMinuteExpired = { exoPlayer.pause() },
            onEndOfEpisodeChanged = { enabled -> exoPlayer.setPauseAtEndOfMediaItems(enabled) },
        )
        synchronizer = QueueSynchronizer(Media3QueuePlaylist(exoPlayer), PlaybackMediaItems::forEntry)
        mediaSession = MediaLibrarySession.Builder(this, exoPlayer, object : LibrarySessionCallback(
            library = library,
            scope = serviceScope,
            context = this,
            controllerPolicy = controllerPolicy,
        ) {
            override fun onConnect(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
            ): MediaSession.ConnectionResult {
                val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                    .buildUpon()
                    .apply {
                        if (controllerPolicy.capabilities(controller).customCommands) {
                            add(SessionCommand(SleepTimer.ACTION_SET_SLEEP_TIMER, Bundle.EMPTY))
                            add(SessionCommand(SleepTimer.ACTION_GET_SLEEP_TIMER, Bundle.EMPTY))
                            add(SessionCommand(SleepTimer.ACTION_EXTEND_SLEEP_TIMER, Bundle.EMPTY))
                            add(SessionCommand(ACTION_PLAY_EPISODE, Bundle.EMPTY))
                        }
                    }
                    .build()
                return MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                    .setAvailableSessionCommands(commands)
                    .build()
            }

            override fun onCustomCommand(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                customCommand: SessionCommand,
                args: Bundle,
            ): ListenableFuture<SessionResult> = when {
                !controllerPolicy.capabilities(controller).customCommands -> Futures.immediateFuture(
                    SessionResult(SessionError.ERROR_PERMISSION_DENIED),
                )

                customCommand.customAction == SleepTimer.ACTION_SET_SLEEP_TIMER -> {
                    val preset = SleepTimerPreset.fromName(args.getString(SleepTimer.KEY_SLEEP_PRESET))
                    sleepTimer?.set(preset)
                    val currentId = player?.currentMediaItem?.mediaId
                    if (preset.chapterCount > 0 && currentId != null) {
                        serviceScope.launch { refreshChapterTarget(currentId) }
                    } else {
                        chapterTargetMs = null
                    }
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }

                customCommand.customAction == SleepTimer.ACTION_EXTEND_SLEEP_TIMER -> {
                    sleepTimer?.extend(args.getInt(SleepTimer.KEY_SLEEP_EXTEND_MINUTES))
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }

                customCommand.customAction == SleepTimer.ACTION_GET_SLEEP_TIMER -> {
                    broadcastSleepTimer()
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }

                customCommand.customAction == ACTION_PLAY_EPISODE -> {
                    val episodeId = args.getString(KEY_PLAY_EPISODE_ID)
                    val startPositionMs = args.getLong(KEY_START_POSITION_MS, -1L)
                        .takeIf { it >= 0 }
                    if (episodeId != null) {
                        log.info(
                            "playback",
                            "PlaybackService command play episode=$episodeId position=${startPositionMs ?: "resume"}",
                        )
                        startEpisode(episodeId, startPositionMs)
                    } else {
                        log.warn("playback", "PlaybackService command play received without an episode id")
                    }
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }

                else -> super.onCustomCommand(session, controller, customCommand, args)
            }

            override fun onMediaButtonEvent(
                session: MediaSession,
                controllerInfo: MediaSession.ControllerInfo,
                intent: Intent,
            ): Boolean {
                if (intent.action != Intent.ACTION_MEDIA_BUTTON) return false
                val event = intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                    ?: return false
                val direction = mediaButtonSeekDirection(event.keyCode) ?: return false
                if (event.action == KeyEvent.ACTION_DOWN) {
                    if (direction > 0) exoPlayer.seekForward() else exoPlayer.seekBack()
                }
                return true
            }

            override fun onAddMediaItems(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: List<MediaItem>,
            ): ListenableFuture<List<MediaItem>> {
                if (!controllerPolicy.capabilities(controller).queueMutations) {
                    return Futures.immediateFuture(emptyList())
                }
                val primary = mediaItems.firstOrNull()
                    ?: return Futures.immediateFuture(emptyList())
                val future = SettableFuture.create<List<MediaItem>>()
                serviceScope.launch {
                    val primaryId = PodcastLibrary.episodeIdFromItemId(primary.mediaId)
                    if (primaryId == null) {
                        log.warn("playback", "PlaybackService rejected unplayable media item ${primary.mediaId}")
                        future.setException(
                            IllegalArgumentException("Unplayable media item ${primary.mediaId}"),
                        )
                        return@launch
                    }
                    val primaryQueued = queue.isQueued(primaryId)
                    if (!startEpisodeNow(primaryId)) {
                        log.warn("playback", "PlaybackService could not start episode $primaryId")
                        future.setException(
                            IllegalArgumentException("Unplayable media item ${primary.mediaId}"),
                        )
                        return@launch
                    }
                    val accepted = mutableListOf<MediaItem>()
                    if (!primaryQueued) accepted += primary
                    mediaItems.drop(1).forEach { item ->
                        val episodeId = PodcastLibrary.episodeIdFromItemId(item.mediaId)
                            ?: return@forEach
                        if (episodes.playableEpisode(episodeId) == null) return@forEach
                        if (queue.isQueued(episodeId)) return@forEach
                        queue.enqueue(episodeId)
                        accepted += item
                    }
                    future.set(accepted)
                }
                return future
            }

            override fun onSetMediaItems(
                session: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: List<MediaItem>,
                startIndex: Int,
                startPositionMs: Long,
            ): ListenableFuture<MediaItemsWithStartPosition> {
                if (!controllerPolicy.capabilities(controller).queueMutations) {
                    return Futures.immediateFuture(MediaItemsWithStartPosition(emptyList(), 0, 0))
                }
                val future = SettableFuture.create<MediaItemsWithStartPosition>()
                serviceScope.launch {
                    val episodeId = episodeIdToStart(mediaItems, startIndex)
                    if (
                        episodeId == null ||
                        !startEpisodeNow(episodeId, startPositionMs.takeIf { it >= 0 })
                    ) {
                        log.warn(
                            "playback",
                            "PlaybackService found no playable episode in selection (startIndex=$startIndex)",
                        )
                        future.setException(
                            IllegalArgumentException("No playable episode in selection"),
                        )
                        return@launch
                    }
                    val entries = queue.queueEntries()
                    val queueIndex = entries.indexOfFirst { it.episodeId == episodeId }
                    val entry = entries.getOrNull(queueIndex)
                    if (entry == null) {
                        future.setException(
                            IllegalArgumentException("No playable episode in selection"),
                        )
                        return@launch
                    }
                    val resumeMs = PlaybackRules.resumePositionMs(
                        positionMs = entry.playbackPositionMs,
                        durationMs = (entry.durationSeconds ?: 0) * 1000,
                    )
                    val startAtMs = if (startPositionMs >= 0) {
                        startPositionMs
                    } else {
                        val targetMs = PlaybackRules.skipIntroTargetMs(resumeMs, skipFirstFor(episodeId))
                        statsRecorder?.noteIntroSkip(episodeId, targetMs - resumeMs)
                        targetMs
                    }
                    future.set(
                        MediaItemsWithStartPosition(
                            entries.map(PlaybackMediaItems::forEntry),
                            queueIndex,
                            startAtMs,
                        ),
                    )
                }
                return future
            }

            override fun onPlaybackResumption(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                isForPlayback: Boolean,
            ): ListenableFuture<MediaItemsWithStartPosition> {
                val future = SettableFuture.create<MediaItemsWithStartPosition>()
                serviceScope.launch {
                    val entries = queue.queueEntries()
                    if (entries.isEmpty()) {
                        future.set(MediaItemsWithStartPosition(emptyList(), 0, 0))
                        return@launch
                    }
                    val head = entries.first()
                    val resumeMs = PlaybackRules.resumePositionMs(
                        positionMs = head.playbackPositionMs,
                        durationMs = (head.durationSeconds ?: 0) * 1000,
                    )
                    val targetMs = PlaybackRules.skipIntroTargetMs(resumeMs, skipFirstFor(head.episodeId))
                    statsRecorder?.noteIntroSkip(head.episodeId, targetMs - resumeMs)
                    future.set(
                        MediaItemsWithStartPosition(
                            entries.map(PlaybackMediaItems::forEntry),
                            0,
                            targetMs,
                        ),
                    )
                }
                return future
            }
        })
            .setSessionActivity(
                PendingIntent.getActivity(
                    this,
                    0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .setMediaButtonPreferences(
                playbackMediaButtonPreferences(
                    SettingsStore.DEFAULT_SKIP_BACK_SECONDS,
                    SettingsStore.DEFAULT_SKIP_FORWARD_SECONDS,
                ),
            )
            .build()
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this)
                .setChannelId("playback")
                .setChannelName(R.string.playback_channel_name)
                .build(),
        )
        exoPlayer.addListener(playerListener)
        serviceScope.launch {
            queue.observeQueueEntries().collect { entries ->
                synchronizer?.sync(entries, exoPlayer.currentPosition)
            }
        }
        serviceScope.launch {
            settings.skipSilence.collect { enabled ->
                statsRecorder?.setSkipSilence(enabled)
                if (PlaybackCapabilities.SKIP_SILENCE_SUPPORTED) {
                    exoPlayer.setSkipSilenceEnabled(enabled)
                }
            }
        }
        serviceScope.launch {
            settings.smartDownload.collect {
                smartDownloadEnabled = it
                updateActivePlaybackWork()
            }
        }
        serviceScope.launch {
            settings.volumeBoost.collect { enabled ->
                if (!PlaybackCapabilities.VOLUME_BOOST_SUPPORTED) {
                    volumeBoost?.release()
                } else {
                    volumeBoost?.update(enabled, exoPlayer.audioSessionId)
                }
            }
        }
        serviceScope.launch {
            settings.defaultSpeed.collect { speed ->
                val episodeId = exoPlayer.currentMediaItem?.mediaId ?: return@collect
                val episode = episodes.getEpisode(episodeId) ?: return@collect
                if (episode.speedOverride == null) {
                    exoPlayer.setPlaybackSpeed(speed)
                }
            }
        }
        serviceScope.launch {
            sleepTimer?.state?.collect { broadcastSleepTimer() }
        }
        serviceScope.launch {
            combine(settings.skipBackSeconds, settings.skipForwardSeconds) { back, forward ->
                back to forward
            }.collect { (back, forward) ->
                exoPlayer.setSeekBackIncrementMs(back * 1000L)
                exoPlayer.setSeekForwardIncrementMs(forward * 1000L)
                mediaSession?.setMediaButtonPreferences(playbackMediaButtonPreferences(back, forward))
            }
        }
        policyWatcher = PlaybackPolicyWatcher(
            scope = serviceScope,
            tickMs = POLICY_TICK_MS,
            isPlaying = { exoPlayer.isPlaying },
            positionMs = { exoPlayer.currentPosition },
            durationMs = { exoPlayer.duration },
            skipLastMs = { currentSkipLastMs },
            chapterTargetMs = { chapterTargetMs },
            onOutroReached = {
                // Removing the outro item can make isPlaying false, which stops the
                // watcher. Do not cancel its one-shot completion before the queue write.
                serviceScope.launch { finishFromOutro() }
            },
            onChapterReached = { finishChapterTimer() },
        )
        updateActivePlaybackWork()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val exoPlayer = player ?: return
        log.info(
            "playback",
            "PlaybackService task removed (playWhenReady=${exoPlayer.playWhenReady}, items=${exoPlayer.mediaItemCount})",
        )
        if (!exoPlayer.playWhenReady || exoPlayer.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        log.info("playback", "PlaybackService destroyed")
        val current = player?.currentMediaItem
        val position = player?.currentPosition ?: 0
        stateWriter?.stop()
        policyWatcher?.stop()
        smartDownloadJob?.cancel()
        smartDownloadJob = null
        sleepTimer?.stop()
        volumeBoost?.release()
        player?.removeListener(playerListener)
        mediaSession?.release()
        player?.release()
        mediaSession = null
        player = null
        serviceScope.cancel()
        finalFlush.start(
            savePosition = {
                if (current != null && position > 0) {
                    episodes.savePlaybackPosition(current.mediaId, position)
                }
            },
            closeListeningSession = { statsRecorder?.stop() },
            onComplete = { completed ->
                if (!completed) log.warn("playback", "Final playback persistence did not complete within its bound")
            },
        )
        super.onDestroy()
    }

    private val playerListener = object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            log.error(
                "playback",
                "PlaybackService error ${error.errorCodeName} (code=${error.errorCode}) " +
                    "episode=${player?.currentMediaItem?.mediaId ?: "-"} " +
                    "pos=${player?.currentPosition ?: 0}",
                error,
            )
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            log.info(
                "playback",
                "PlaybackService media item=${mediaItem?.mediaId ?: "-"} reason=$reason",
            )
            updateActivePlaybackWork()
            val heldEpisodeId = outroPauseEpisodeId
            if (heldEpisodeId != null && mediaItem?.mediaId != heldEpisodeId) {
                outroPauseEpisodeId = null
                serviceScope.launch {
                    queue.remove(heldEpisodeId)
                    if (settings.autoCleanupPlayed.first()) storage.autoCleanup(heldEpisodeId)
                }
            }
            val episodeId = mediaItem?.mediaId ?: return
            currentSkipLastMs = 0L
            chapterTargetMs = null
            serviceScope.launch {
                val episode = episodes.getEpisode(episodeId) ?: return@launch
                player?.setPlaybackSpeed(episode.speedOverride ?: settings.defaultSpeed.first())
                if (episode.played) episodes.setPlayed(episodeId, false)
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                    val skipFirst = skipFirstFor(episodeId)
                    val exoPlayer = player ?: return@launch
                    if (episodeId == exoPlayer.currentMediaItem?.mediaId) {
                        val resumeMs = PlaybackRules.resumePositionMs(
                            positionMs = episode.playbackPositionMs,
                            durationMs = (episode.durationSeconds ?: 0) * 1000,
                        )
                        val targetMs = PlaybackRules.skipIntroTargetMs(resumeMs, skipFirst)
                        if (exoPlayer.currentPosition < targetMs) {
                            if (skipFirst > resumeMs) {
                                statsRecorder?.noteIntroSkip(
                                    episodeId,
                                    skipFirst - exoPlayer.currentPosition,
                                )
                            }
                            suppressNextSeek = true
                            exoPlayer.seekTo(exoPlayer.currentMediaItemIndex, targetMs)
                        }
                    }
                }
                val skipLast = skipLastFor(episodeId)
                if (episodeId == player?.currentMediaItem?.mediaId) currentSkipLastMs = skipLast
                refreshChapterTarget(episodeId)
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            log.info(
                "playback",
                "PlaybackService state=${playbackStateName(playbackState)} " +
                    "episode=${player?.currentMediaItem?.mediaId ?: "-"} pos=${player?.currentPosition ?: 0}",
            )
            if (playbackState == Player.STATE_ENDED) {
                sleepTimer?.clearIfAtEnd()
                serviceScope.launch { onEpisodeEnded() }
            }
            updateActivePlaybackWork()
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            updateActivePlaybackWork()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updateActivePlaybackWork()
            log.info(
                "playback",
                "PlaybackService isPlaying=$isPlaying " +
                    "episode=${player?.currentMediaItem?.mediaId ?: "-"} pos=${player?.currentPosition ?: 0}",
            )
            if (!isPlaying) {
                val current = player?.currentMediaItem
                val positionMs = player?.currentPosition ?: 0
                val durationMs = player?.duration ?: 0
                val stopped = player?.playWhenReady == false
                val pausedAtOutro = current != null && outroPauseEpisodeId == current.mediaId
                serviceScope.launch {
                    persistCurrentPosition()
                    if (stopped && current != null && !pausedAtOutro) {
                        markPlayedIfNearEnd(current.mediaId, positionMs)
                    }
                    val state = sleepTimer?.state?.value
                    if (
                        state is SleepTimerState.Chapters && chapterTargetMs == null &&
                        durationMs > 0 && positionMs >= durationMs - 500
                    ) {
                        sleepTimer?.clearIfAtEnd()
                        player?.setPauseAtEndOfMediaItems(false)
                    }
                }
            }
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            log.info(
                "playback",
                "PlaybackService discontinuity reason=$reason " +
                    "episode=${newPosition.mediaItem?.mediaId ?: "-"} " +
                    "from=${oldPosition.positionMs} to=${newPosition.positionMs}",
            )
            if (oldPosition.mediaItemIndex == newPosition.mediaItemIndex) {
                if (suppressNextSeek) {
                    suppressNextSeek = false
                } else if (
                    reason == Player.DISCONTINUITY_REASON_SEEK ||
                    reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT
                ) {
                    statsRecorder?.noteSeek(newPosition.positionMs - oldPosition.positionMs)
                }
                return
            }
            val oldId = oldPosition.mediaItem?.mediaId ?: return
            val oldPositionMs = oldPosition.positionMs
            serviceScope.launch {
                stateWriter?.persist(PlaybackSnapshot(oldId, oldPositionMs, 0))
                markPlayedIfNearEnd(oldId, oldPositionMs)
            }
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            serviceScope.launch {
                volumeBoost?.update(settings.volumeBoost.first(), audioSessionId)
            }
        }
    }

    private fun updateActivePlaybackWork() {
        val exoPlayer = player ?: return
        // Media3 sets isPlaying false while playWhenReady remains true and buffering.
        // Such a paused wait needs no 500ms/1s/10s UI or persistence polling.
        val active = exoPlayer.isPlaying
        if (active) {
            stateWriter?.start {
                val current = exoPlayer.currentMediaItem
                PlaybackSnapshot(
                    episodeId = current?.mediaId,
                    positionMs = exoPlayer.currentPosition,
                    durationMs = exoPlayer.duration,
                    isPlaying = exoPlayer.isPlaying,
                )
            }
            statsRecorder?.start(serviceScope)
            policyWatcher?.start()
        } else {
            stateWriter?.stop()
            policyWatcher?.stop()
            serviceScope.launch {
                val current = exoPlayer.currentMediaItem
                stateWriter?.persist(
                    PlaybackSnapshot(
                        episodeId = current?.mediaId,
                        positionMs = exoPlayer.currentPosition,
                        durationMs = exoPlayer.duration,
                        isPlaying = exoPlayer.isPlaying,
                    ),
                )
                statsRecorder?.stop()
            }
        }

        // Buffering still has playback demand, but must not drive position/statistics ticks.
        // Only an intentional pause (playWhenReady=false) or no item stops smart downloads.
        if (smartDownloadEnabled && exoPlayer.playWhenReady && exoPlayer.currentMediaItem != null) {
            if (smartDownloadJob?.isActive != true) {
                smartDownloadJob = serviceScope.launch {
                    maybeSmartDownload()
                    while (isActive) {
                        delay(SMART_DOWNLOAD_TICK_MS)
                        maybeSmartDownload()
                    }
                }
            }
        } else {
            smartDownloadJob?.cancel()
            smartDownloadJob = null
        }
    }

    private fun startEpisode(episodeId: String, startPositionMs: Long? = null) {
        serviceScope.launch { startEpisodeNow(episodeId, startPositionMs) }
    }

    private suspend fun skipFirstFor(episodeId: String): Long {
        val episode = episodes.getEpisode(episodeId) ?: return 0L
        return podcasts.getPodcast(episode.podcastId)?.skipFirstMs ?: 0L
    }

    private suspend fun skipLastFor(episodeId: String): Long {
        val episode = episodes.getEpisode(episodeId) ?: return 0L
        return podcasts.getPodcast(episode.podcastId)?.skipLastMs ?: 0L
    }

    private suspend fun startEpisodeNow(episodeId: String, startPositionMs: Long? = null): Boolean {
        if (episodes.playableEpisode(episodeId) == null) {
            log.warn("playback", "PlaybackService cannot start episode $episodeId: not playable")
            return false
        }
        queue.playNow(episodeId)
        val entries = queue.queueEntries()
        val entry = entries.firstOrNull { it.episodeId == episodeId } ?: return false
        val resumeMs = PlaybackRules.resumePositionMs(
            positionMs = entry.playbackPositionMs,
            durationMs = (entry.durationSeconds ?: 0) * 1000,
        )
        val effectiveStart = startPositionMs ?: run {
            val targetMs = PlaybackRules.skipIntroTargetMs(resumeMs, skipFirstFor(episodeId))
            statsRecorder?.noteIntroSkip(episodeId, targetMs - resumeMs)
            targetMs
        }
        log.info(
            "playback",
            "PlaybackService starting episode=$episodeId position=$effectiveStart " +
                "queue=${entries.size} audio=${entry.audioUrl}",
        )
        synchronizer?.sync(
            desired = entries,
            currentPositionMs = player?.currentPosition ?: 0,
            startEpisodeId = episodeId,
            startPositionMs = effectiveStart,
        )
        val played = player?.play()
        log.info("playback", "PlaybackService play() for episode=$episodeId returned=$played")
        return true
    }

    private suspend fun maybeSmartDownload() {
        if (!smartDownloadEnabled) return
        val exoPlayer = player ?: return
        val episodeId = exoPlayer.currentMediaItem?.mediaId ?: return
        val episode = episodes.getEpisode(episodeId) ?: return
        if (
            !SmartDownloadPolicy.shouldRequest(
                enabled = true,
                positionMs = exoPlayer.currentPosition,
                alreadyRequested = episodeId in smartDownloadRequested,
                downloadState = episode.downloadState,
                played = episode.played,
            )
        ) {
            return
        }
        if (
            !SmartDownloadPolicy.limitsAllow(
                wifiOnly = settings.wifiOnly.first(),
                unmetered = network.isUnmetered(),
                storageCapPaused = storage.isOverCapWithOnlyUnplayed(settings.storageCapBytes.first()),
            )
        ) {
            return
        }
        smartDownloadRequested += episodeId
        enqueuer.enqueue(episodeId, expedited = true)
    }

    private suspend fun persistCurrentPosition() {
        val current = player?.currentMediaItem ?: return
        stateWriter?.persist(
            PlaybackSnapshot(
                episodeId = current.mediaId,
                positionMs = player?.currentPosition ?: 0,
                durationMs = player?.duration ?: 0,
            ),
        )
    }

    private suspend fun markPlayedIfNearEnd(episodeId: String, positionMs: Long) {
        val episode = episodes.getEpisode(episodeId) ?: return
        if (PlaybackRules.shouldMarkPlayed(positionMs, (episode.durationSeconds ?: 0) * 1000)) {
            episodes.setPlayed(episodeId, true)
            queue.remove(episodeId)
            if (settings.autoCleanupPlayed.first()) storage.autoCleanup(episodeId)
        }
    }

    private suspend fun onEpisodeEnded() {
        val episodeId = player?.currentMediaItem?.mediaId ?: return
        if (outroPauseEpisodeId == episodeId) outroPauseEpisodeId = null
        episodes.setPlayed(episodeId, true)
        queue.remove(episodeId)
        if (settings.autoCleanupPlayed.first()) storage.autoCleanup(episodeId)
    }

    private suspend fun finishFromOutro() {
        if (finishingOutro) return
        val exoPlayer = player ?: return
        val episodeId = exoPlayer.currentMediaItem?.mediaId ?: return
        val skipLastMs = currentSkipLastMs
        finishingOutro = true
        try {
            currentSkipLastMs = 0L
            val durationMs = exoPlayer.duration
            if (durationMs > 0) {
                statsRecorder?.noteOutroSkip(
                    episodeId,
                    (durationMs - exoPlayer.currentPosition).coerceAtLeast(0),
                )
            }
            episodes.setPlayed(episodeId, true)
            if (PlaybackRules.pausesAtOutro(sleepTimer?.state?.value, chapterTargetMs)) {
                // Hold the finished episode as the current item so the queue
                // collector cannot advance to the next entry before the pause
                // lands. Its removal and cleanup are deferred until it leaves.
                outroPauseEpisodeId = episodeId
                chapterTargetMs = null
                sleepTimer?.clearIfAtEnd()
                exoPlayer.setPauseAtEndOfMediaItems(false)
                if (durationMs > 0 && skipLastMs > 0) {
                    val outroStartMs = (durationMs - skipLastMs).coerceAtLeast(0)
                    if (outroStartMs != exoPlayer.currentPosition) {
                        suppressNextSeek = true
                        exoPlayer.seekTo(exoPlayer.currentMediaItemIndex, outroStartMs)
                    }
                }
                exoPlayer.pause()
            } else {
                if (settings.autoCleanupPlayed.first()) storage.autoCleanup(episodeId)
                queue.remove(episodeId)
                synchronizer?.sync(queue.queueEntries(), exoPlayer.currentPosition)
                exoPlayer.play()
            }
        } finally {
            finishingOutro = false
        }
    }

    private suspend fun finishChapterTimer() {
        if (sleepTimer?.state?.value !is SleepTimerState.Chapters) {
            chapterTargetMs = null
            return
        }
        chapterTargetMs = null
        sleepTimer?.set(SleepTimerPreset.OFF)
        player?.pause()
    }

    private suspend fun refreshChapterTarget(episodeId: String) {
        if (episodeId != player?.currentMediaItem?.mediaId) return
        val state = sleepTimer?.state?.value
        if (state !is SleepTimerState.Chapters) {
            chapterTargetMs = null
            return
        }
        val starts = chapters.chaptersForEpisode(episodeId).map { it.startMs }
        val target = PlaybackRules.chapterSleepTargetMs(
            positionMs = player?.currentPosition ?: 0,
            chapterStarts = starts,
            chapterCount = state.preset.chapterCount,
        )
        chapterTargetMs = target
        player?.setPauseAtEndOfMediaItems(target == null)
    }

    private fun broadcastSleepTimer() {
        val session = mediaSession ?: return
        val state = sleepTimer?.state?.value ?: SleepTimerState.Off
        val preset = when (state) {
            is SleepTimerState.Countdown -> state.preset
            is SleepTimerState.Chapters -> state.preset
            SleepTimerState.EndOfEpisode -> SleepTimerPreset.END_OF_EPISODE
            SleepTimerState.Off -> SleepTimerPreset.OFF
        }
        session.broadcastCustomCommand(
            SessionCommand(SleepTimer.ACTION_SLEEP_TIMER_STATE, Bundle.EMPTY),
            Bundle().apply {
                putLong(SleepTimer.KEY_SLEEP_REMAINING_MS, (state as? SleepTimerState.Countdown)?.remainingMs ?: 0)
                putBoolean(SleepTimer.KEY_SLEEP_END_OF_EPISODE, state is SleepTimerState.EndOfEpisode)
                putString(SleepTimer.KEY_SLEEP_PRESET, preset.name)
            },
        )
    }

    companion object {
        const val ACTION_PLAY_EPISODE = "com.crowleysimon.podcasts.PLAY_EPISODE"
        const val KEY_PLAY_EPISODE_ID = "playEpisodeId"
        const val KEY_START_POSITION_MS = "startPositionMs"
        const val POLICY_TICK_MS = 500L
        const val SMART_DOWNLOAD_TICK_MS = 1_000L
    }
}
