package com.crowleysimon.podcasts.ui.screens.queue

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.QueueListItem
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.PlayerState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class QueueViewModel @Inject constructor(
    private val queue: QueueRepository,
    private val episodes: EpisodeRepository,
    private val coordinator: PlaybackCoordinator,
    private val connection: PlaybackConnection,
) : ViewModel() {
    val entries: StateFlow<List<QueueListItem>> = queue.observeQueueEntries()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playerState: StateFlow<PlayerState> = connection.state

    val current: StateFlow<QueueListItem?> =
        combine(entries, connection.state) { list, state ->
            list.firstOrNull { it.episodeId == state.currentEpisodeId }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun jumpTo(episodeId: String) {
        viewModelScope.launch { coordinator.jumpTo(episodeId) }
    }

    fun playNext(episodeId: String) {
        viewModelScope.launch { coordinator.playNext(episodeId) }
    }

    fun moveUp(episodeId: String) {
        viewModelScope.launch { coordinator.moveInQueue(episodeId, -1) }
    }

    fun moveDown(episodeId: String) {
        viewModelScope.launch { coordinator.moveInQueue(episodeId, 1) }
    }

    fun remove(episodeId: String) {
        viewModelScope.launch { coordinator.removeFromQueue(episodeId) }
    }

    fun moveToTop(episodeId: String) {
        viewModelScope.launch { coordinator.moveToTop(episodeId) }
    }

    fun clear() {
        viewModelScope.launch { queue.clear() }
    }

    fun markAllPlayedAndClear() {
        viewModelScope.launch {
            val entries = queue.queueEntries()
            queue.clear()
            entries.forEach { episodes.setPlayed(it.episodeId, true) }
        }
    }
}
