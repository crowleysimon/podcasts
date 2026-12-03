package com.crowleysimon.podcasts.ui.screens.nowplaying

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.podcasts.data.ChapterEntity
import com.crowleysimon.podcasts.data.ChapterRepository
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.playback.SleepTimerPreset
import com.crowleysimon.podcasts.settings.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class NowPlayingViewModel @Inject constructor(
    private val episodes: EpisodeRepository,
    private val podcasts: PodcastRepository,
    chapters: ChapterRepository,
    private val queue: QueueRepository,
    private val downloads: DownloadRepository,
    private val enqueuer: DownloadEnqueuer,
    private val coordinator: PlaybackCoordinator,
    private val connection: PlaybackConnection,
    private val settings: SettingsStore,
) : ViewModel() {
    val playerState: StateFlow<PlayerState> = connection.state

    val episode: StateFlow<EpisodeEntity?> = connection.state
        .map { it.currentEpisodeId }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(null) else episodes.observeEpisode(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val podcast: StateFlow<PodcastEntity?> = episode
        .map { it?.podcastId }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(null) else podcasts.observePodcast(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val chapters: StateFlow<List<ChapterEntity>> = episode
        .map { it?.id }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else chapters.observeChapters(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val queueSize: StateFlow<Int> = combine(queue.observeQueueEntries(), connection.state) { entries, state ->
        entries.count { it.episodeId != state.currentEpisodeId }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val defaultSpeed: StateFlow<Float> = settings.defaultSpeed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 1.0f)

    val skipBackSeconds: StateFlow<Int> = settings.skipBackSeconds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsStore.DEFAULT_SKIP_BACK_SECONDS)

    val skipForwardSeconds: StateFlow<Int> = settings.skipForwardSeconds
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsStore.DEFAULT_SKIP_FORWARD_SECONDS)

    fun togglePlayPause() {
        viewModelScope.launch { coordinator.togglePlayPause() }
    }

    fun seekBy(deltaMs: Long) {
        viewModelScope.launch { coordinator.seekBy(deltaMs) }
    }

    fun setSpeed(speed: Float) {
        viewModelScope.launch { coordinator.setSpeed(speed) }
    }

    fun resetSpeedToDefault() {
        viewModelScope.launch { coordinator.resetSpeedToDefault() }
    }

    fun setSleepTimer(preset: SleepTimerPreset) {
        viewModelScope.launch { coordinator.setSleepTimer(preset) }
    }

    fun extendSleepTimer(minutes: Int) {
        viewModelScope.launch { coordinator.extendSleepTimer(minutes) }
    }

    fun download(episodeId: String) {
        viewModelScope.launch { enqueuer.enqueue(episodeId, expedited = true) }
    }

    fun deleteDownload(episodeId: String) {
        viewModelScope.launch { downloads.reset(episodeId) }
    }

    fun markPlayed(episodeId: String, played: Boolean) {
        viewModelScope.launch { coordinator.markPlayed(episodeId, played) }
    }
}
