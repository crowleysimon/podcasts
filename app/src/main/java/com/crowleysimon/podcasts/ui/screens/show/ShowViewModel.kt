package com.crowleysimon.podcasts.ui.screens.show

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeFilter
import com.crowleysimon.podcasts.data.EpisodeListItem
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.ui.screens.home.RefreshUiState
import com.crowleysimon.podcasts.work.Refresher
import com.crowleysimon.podcasts.ui.format.nowTicker
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class FilterDirection { PREVIOUS, NEXT }

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ShowViewModel @Inject constructor(
    private val podcasts: PodcastRepository,
    private val episodes: EpisodeRepository,
    private val refresher: Refresher,
    private val coordinator: PlaybackCoordinator,
    private val enqueuer: DownloadEnqueuer,
    private val storage: StorageManager,
    private val clock: Clock,
) : ViewModel() {
    /** Ticks so relative times age on screen; the clock is the injected one. */
    val now: StateFlow<Long> = nowTicker(clock, intervalMs = 60_000L)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), clock.millis())

    private val _podcastId = MutableStateFlow<String?>(null)

    private val _filter = MutableStateFlow(EpisodeFilter.ALL)
    val filter: StateFlow<EpisodeFilter> = _filter

    private val _refreshState = MutableStateFlow<RefreshUiState>(RefreshUiState.Idle)
    val refreshState: StateFlow<RefreshUiState> = _refreshState

    val podcast: StateFlow<PodcastEntity?> = _podcastId
        .flatMapLatest { id ->
            if (id == null) flowOf(null) else podcasts.observePodcast(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val episodeItems: StateFlow<List<EpisodeListItem>> =
        combine(_podcastId, _filter) { id, filter -> id to filter }
            .flatMapLatest { (id, filter) ->
                if (id == null) flowOf(emptyList()) else episodes.observeShowEpisodes(id, filter)
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** All episodes in the show, ignoring the filter, so the header total stays stable. */
    val totalEpisodeCount: StateFlow<Int> =
        _podcastId
            .flatMapLatest { id ->
                if (id == null) {
                    flowOf(0)
                } else {
                    episodes.observeShowEpisodes(id, EpisodeFilter.ALL).map { it.size }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun observe(podcastId: String) {
        _podcastId.value = podcastId
    }

    fun cycleFilter(direction: FilterDirection = FilterDirection.NEXT) {
        val filters = EpisodeFilter.entries
        val step = if (direction == FilterDirection.NEXT) 1 else -1
        _filter.value = filters[(filters.indexOf(_filter.value) + step + filters.size) % filters.size]
    }

    fun refreshNow() {
        val podcastId = _podcastId.value ?: return
        viewModelScope.launch {
            _refreshState.value = RefreshUiState.Refreshing
            _refreshState.value = RefreshUiState.Done(refresher.refreshFeed(podcastId))
        }
    }

    fun setAutoDownload(enabled: Boolean, count: Int) {
        val podcastId = _podcastId.value ?: return
        viewModelScope.launch {
            podcasts.setAutoDownload(podcastId, enabled)
            podcasts.setAutoDownloadCount(podcastId, count)
        }
    }

    fun cycleAutoDownload() {
        val podcastId = _podcastId.value ?: return
        viewModelScope.launch {
            val podcast = podcasts.getPodcast(podcastId) ?: return@launch
            if (podcast.autoDownload) {
                podcasts.setAutoDownload(podcastId, false)
            } else {
                podcasts.setAutoDownload(podcastId, true)
                podcasts.setAutoDownloadCount(podcastId, nextAutoDownloadCount(podcast.autoDownloadCount))
            }
        }
    }

    fun toggleNotify() {
        val podcastId = _podcastId.value ?: return
        viewModelScope.launch {
            val podcast = podcasts.getPodcast(podcastId) ?: return@launch
            podcasts.setNotifyNewEpisodes(podcastId, !podcast.notifyNewEpisodes)
        }
    }

    fun cycleSkipFirst() {
        val podcastId = _podcastId.value ?: return
        viewModelScope.launch {
            val podcast = podcasts.getPodcast(podcastId) ?: return@launch
            podcasts.setSkipFirstMs(podcastId, nextSkipMs(podcast.skipFirstMs))
        }
    }

    fun cycleSkipLast() {
        val podcastId = _podcastId.value ?: return
        viewModelScope.launch {
            val podcast = podcasts.getPodcast(podcastId) ?: return@launch
            podcasts.setSkipLastMs(podcastId, nextSkipMs(podcast.skipLastMs))
        }
    }

    fun markAllPlayed() {
        val podcastId = _podcastId.value ?: return
        viewModelScope.launch { episodes.markAllPlayed(podcastId) }
    }

    fun unsubscribe(onDone: () -> Unit) {
        val podcastId = _podcastId.value ?: return
        viewModelScope.launch {
            episodes.observeShowEpisodes(podcastId, EpisodeFilter.ALL).first()
                .map { it.episode }
                .filter { it.downloadState != DownloadState.NONE.name }
                .forEach { enqueuer.cancel(it.id) }
            storage.deletePodcastDownloads(podcastId)
            podcasts.deletePodcast(podcastId)
            onDone()
        }
    }

    fun togglePlayPause() {
        viewModelScope.launch { coordinator.togglePlayPause() }
    }

    companion object {
        private val AUTO_DOWNLOAD_COUNTS = listOf(0, 1, 3, 5, 10)

        val SKIP_PRESETS = listOf(0L, 15_000L, 30_000L, 45_000L, 60_000L, 90_000L, 120_000L)

        fun nextSkipMs(current: Long): Long =
            SKIP_PRESETS[(SKIP_PRESETS.indexOf(current).coerceAtLeast(0) + 1) % SKIP_PRESETS.size]

        fun nextAutoDownloadCount(count: Int): Int =
            AUTO_DOWNLOAD_COUNTS[
                (AUTO_DOWNLOAD_COUNTS.indexOf(count).coerceAtLeast(0) + 1) % AUTO_DOWNLOAD_COUNTS.size
            ].coerceAtLeast(1)
    }
}
