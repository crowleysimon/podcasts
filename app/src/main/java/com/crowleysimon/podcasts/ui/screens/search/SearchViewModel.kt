package com.crowleysimon.podcasts.ui.screens.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.podcasts.data.EpisodeListItem
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.crowleysimon.podcasts.network.FeedUrl
import com.crowleysimon.podcasts.network.PodcastSearchClient
import com.crowleysimon.podcasts.network.PodcastSearchResult
import com.crowleysimon.podcasts.ui.format.nowTicker
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface SearchItem {
    data class Header(val title: String) : SearchItem
    data class EpisodeResult(val item: EpisodeListItem) : SearchItem
    data class ShowResult(val item: PodcastEntity) : SearchItem
    data class ItunesResult(
        val result: PodcastSearchResult,
        val subscribedPodcastId: String?,
    ) : SearchItem

    data object Retry : SearchItem

    /** The focusable prompt shown while the body has nothing else for the query. */
    data object Empty : SearchItem
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val podcasts: PodcastRepository,
    private val episodes: EpisodeRepository,
    private val searchClient: PodcastSearchClient,
    private val clock: Clock,
    private val log: DiagnosticLog = DiagnosticLog.NoOp,
) : ViewModel() {
    /** Ticks so relative times age on screen; the clock is the injected one. */
    val now: StateFlow<Long> = nowTicker(clock, intervalMs = 60_000L)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), clock.millis())

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query

    private val _submitted = MutableStateFlow("")
    val submitted: StateFlow<String> = _submitted

    private val _itunes = MutableStateFlow<List<PodcastSearchResult>>(emptyList())

    private val _error = MutableStateFlow(false)
    val error: StateFlow<Boolean> = _error

    /** True from `runSearch` until the current request lands. */
    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching

    private var searchGeneration = 0
    private var searchJob: Job? = null

    private val subscribedByUrl: StateFlow<Map<String, String>> = podcasts.observePodcasts()
        .map { shows -> shows.associate { FeedUrl.normalize(it.feedUrl) to it.id } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val items: StateFlow<List<SearchItem>> = combine(
        _submitted.flatMapLatest { term ->
            if (term.isBlank()) flowOf(emptyList()) else episodes.searchEpisodes(term, 5)
        },
        _submitted.flatMapLatest { term ->
            if (term.isBlank()) flowOf(emptyList()) else podcasts.searchPodcasts(term, 3)
        },
        _itunes,
        _error,
        subscribedByUrl,
    ) { localEpisodes, localShows, itunes, error, subscribed ->
        buildList {
            if (localEpisodes.isNotEmpty()) {
                add(SearchItem.Header("In your subscriptions"))
                addAll(localEpisodes.map { SearchItem.EpisodeResult(it) })
            }
            if (localShows.isNotEmpty()) {
                add(SearchItem.Header("Shows"))
                addAll(localShows.map { SearchItem.ShowResult(it) })
            }
            if (itunes.isNotEmpty()) {
                add(SearchItem.Header("Apple Podcasts"))
                addAll(
                    itunes.distinctBy { FeedUrl.normalize(it.feedUrl) }.map { result ->
                        SearchItem.ItunesResult(
                            result = result,
                            subscribedPodcastId = subscribed[FeedUrl.normalize(result.feedUrl)],
                        )
                    },
                )
            }
            if (error) add(SearchItem.Retry)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun setQuery(value: String) {
        _query.value = value
    }

    fun runSearch() {
        val term = _query.value.trim()
        _submitted.value = term
        searchJob?.cancel()
        _itunes.value = emptyList()
        _error.value = false
        val generation = ++searchGeneration
        if (term.isEmpty()) {
            _searching.value = false
            return
        }
        _searching.value = true
        searchJob = viewModelScope.launch {
            try {
                _itunes.value = searchClient.search(term)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                log.error("search", "Search failed for query \"$term\"", throwable)
                _itunes.value = emptyList()
                _error.value = true
            } finally {
                // A cancelled older request must not clear a newer one's flag.
                if (generation == searchGeneration) _searching.value = false
            }
        }
    }
}
