package com.crowleysimon.podcasts.ui.screens.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.podcasts.data.ListeningStatsRepository
import com.crowleysimon.podcasts.data.ListeningTotals
import com.crowleysimon.podcasts.ui.format.Formatters
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.Instant
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

data class StatsUiState(
    val hasData: Boolean = false,
    val listened: String = "0 s",
    val saved: String = "0 s",
    val speedSaved: String = "0 s",
    val silenceSaved: String = "0 s",
    val skipSaved: String = "0 s",
    val episodesFinished: Int = 0,
    val trackingSince: String? = null,
)

@HiltViewModel
class StatsViewModel @Inject constructor(
    stats: ListeningStatsRepository,
    private val clock: Clock,
) : ViewModel() {
    val state: StateFlow<StatsUiState> = stats.observeTotals()
        .map { it.toUiState() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsUiState())

    private fun ListeningTotals.toUiState() = StatsUiState(
        hasData = trackingSince != null,
        listened = Formatters.statDuration(listenedMs),
        saved = Formatters.statDuration(speedSavedMs + silenceSavedMs + skipSavedMs),
        speedSaved = Formatters.statDuration(speedSavedMs),
        silenceSaved = Formatters.statDuration(silenceSavedMs),
        skipSaved = Formatters.statDuration(skipSavedMs),
        episodesFinished = finishedEpisodes,
        trackingSince = trackingSince?.let(::formatDate),
    )

    private fun formatDate(epochMillis: Long): String =
        Instant.ofEpochMilli(epochMillis).atZone(clock.zone).toLocalDate()
            .format(DateTimeFormatter.ofPattern("d MMM yyyy"))
}
