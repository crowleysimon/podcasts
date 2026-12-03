package com.crowleysimon.podcasts.ui.components

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlayerState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class MiniPlayerInfo(
    val episode: EpisodeEntity,
    val podcastTitle: String,
    val podcastImageUrl: String?,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MiniPlayerViewModel @Inject constructor(
    private val episodes: EpisodeRepository,
    private val podcasts: PodcastRepository,
    private val connection: PlaybackConnection,
) : ViewModel() {
    val playerState: StateFlow<PlayerState> = connection.state

    val info: StateFlow<MiniPlayerInfo?> = connection.state
        .map { it.currentEpisodeId }
        .distinctUntilChanged()
        .flatMapLatest { episodeId ->
            if (episodeId == null) {
                flowOf(null)
            } else {
                episodes.observeEpisode(episodeId).flatMapLatest { episode ->
                    if (episode == null) {
                        flowOf(null)
                    } else {
                        podcasts.observePodcast(episode.podcastId).map { podcast ->
                            MiniPlayerInfo(episode, podcast?.title.orEmpty(), podcast?.imageUrl)
                        }
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
