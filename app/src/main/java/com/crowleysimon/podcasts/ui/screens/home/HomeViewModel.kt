package com.crowleysimon.podcasts.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.podcasts.data.EpisodeListItem
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.ui.format.Formatters
import com.crowleysimon.podcasts.ui.format.nowTicker
import com.crowleysimon.podcasts.work.RefreshScheduler
import com.crowleysimon.podcasts.work.RefreshSummary
import com.crowleysimon.podcasts.work.Refresher
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeContent(
    val inProgress: List<EpisodeListItem> = emptyList(),
    val newReleases: List<EpisodeListItem> = emptyList(),
    val refreshFailed: Boolean = false,
)

sealed interface RefreshUiState {
    data object Idle : RefreshUiState
    data object Refreshing : RefreshUiState
    data class Done(val summary: RefreshSummary) : RefreshUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val podcasts: PodcastRepository,
    private val episodes: EpisodeRepository,
    private val refresher: Refresher,
    private val scheduler: RefreshScheduler,
    private val settings: SettingsStore,
    private val connection: PlaybackConnection,
    private val coordinator: PlaybackCoordinator,
    private val clock: Clock,
) : ViewModel() {
    private val _refreshState = MutableStateFlow<RefreshUiState>(RefreshUiState.Idle)
    val refreshState: StateFlow<RefreshUiState> = _refreshState

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded

    val playerState: StateFlow<PlayerState> = connection.state

    private val currentEpisode: StateFlow<EpisodeListItem?> = connection.state
        .map { it.currentEpisodeId }
        .distinctUntilChanged()
        .flatMapLatest { id ->
            if (id == null) flowOf(null) else episodes.observeEpisodeListItem(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val content: StateFlow<HomeContent> = combine(
        episodes.observeContinueListening(3),
        episodes.observeLatestEpisodes(10),
        podcasts.observePodcasts(),
        connection.state,
        currentEpisode,
    ) { continueListening, latest, shows, player, current ->
        val currentId = player.currentEpisodeId
        val currentItem = current?.takeIf { it.episode.id == currentId }
        HomeContent(
            inProgress = (
                listOfNotNull(currentItem) +
                    continueListening.filterNot { it.episode.id == currentId }
                ).take(3),
            newReleases = latest,
            refreshFailed = shows.any { it.lastResult == "error" },
        )
    }.onEach { _loaded.value = true }
        // Start the Room reads when the ViewModel is created, not when the
        // screen first subscribes, so cached episodes are ready for the first
        // frame instead of after a visible empty-state delay.
        .stateIn(viewModelScope, SharingStarted.Eagerly, HomeContent())

    /**
     * What the header's second line should say, as data rather than as English.
     * A ViewModel has no Context, so the wording is resolved in HomeScreen where
     * the string resources are reachable.
     */
    sealed interface Subtitle {
        data object None : Subtitle
        data object SkippedMetered : Subtitle
        data class RefreshedJustNow(val newEpisodes: Int) : Subtitle
        data object Refreshing : Subtitle
        data class LastUpdated(val epochMillis: Long, val nowMillis: Long) : Subtitle
    }

    /**
     * Ticks so relative times age on screen without the composable having to
     * read the wall clock, which the s3-injected-clock rule does not allow.
     */
    val now: StateFlow<Long> = nowTicker(clock, intervalMs = 60_000L)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), clock.millis())

    val subtitle: StateFlow<Subtitle> = combine(
        podcasts.observePodcasts(),
        _refreshState,
    ) { shows, refresh ->
        when (refresh) {
            is RefreshUiState.Done -> if (refresh.summary.skippedMetered) {
                Subtitle.SkippedMetered
            } else {
                Subtitle.RefreshedJustNow(refresh.summary.newEpisodes)
            }
            is RefreshUiState.Refreshing -> Subtitle.Refreshing
            RefreshUiState.Idle -> shows
                .maxByOrNull { it.lastFetchedAt ?: 0 }
                ?.lastFetchedAt
                ?.let { Subtitle.LastUpdated(it, clock.millis()) }
                ?: Subtitle.None
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Subtitle.None)

    init {
        scheduler.schedulePeriodic()
        viewModelScope.launch {
            // Let the cached Room rows reach the first frame before starting
            // any network refresh, so a slow feed cannot hold up the list.
            _loaded.first { it }
            val intervalMs = settings.refreshIntervalMinutes.first() * 60_000L
            val newest = podcasts.observePodcasts().first()
                .maxOfOrNull { it.lastFetchedAt ?: 0L } ?: 0L
            if (newest > 0 && clock.millis() - newest > intervalMs) {
                _refreshState.value = RefreshUiState.Done(refresher.refreshAll())
            }
        }
    }

    fun refreshNow() {
        viewModelScope.launch {
            _refreshState.value = RefreshUiState.Refreshing
            _refreshState.value = RefreshUiState.Done(refresher.refreshAll())
        }
    }

    fun togglePlayPause() {
        viewModelScope.launch { coordinator.togglePlayPause() }
    }
}
