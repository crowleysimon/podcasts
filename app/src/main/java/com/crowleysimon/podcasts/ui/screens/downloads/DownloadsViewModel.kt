package com.crowleysimon.podcasts.ui.screens.downloads

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.EpisodeListItem
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.ui.format.Formatters
import com.crowleysimon.podcasts.ui.format.nowTicker
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface DownloadItem {
    data object Storage : DownloadItem
    data class Header(val title: String) : DownloadItem
    data class Failed(val item: EpisodeListItem) : DownloadItem
    data class Queued(val item: EpisodeListItem) : DownloadItem
    data class Downloading(val item: EpisodeListItem) : DownloadItem
    data class Downloaded(val item: EpisodeListItem) : DownloadItem
    data object RetryAll : DownloadItem
}

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val downloads: DownloadRepository,
    private val enqueuer: DownloadEnqueuer,
    private val settings: SettingsStore,
    private val clock: Clock,
) : ViewModel() {
    /** Ticks so relative times age on screen; the clock is the injected one. */
    val now: StateFlow<Long> = nowTicker(clock, intervalMs = 60_000L)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), clock.millis())

    val storageSummary: StateFlow<String> = combine(
        downloads.observeDownloaded(),
        settings.storageCapBytes,
    ) { downloaded, cap ->
        "Storage: ${Formatters.bytes(downloaded.sumOf { it.episode.downloadedBytes })} of ${Formatters.bytes(cap)}"
    }.stateIn(viewModelScope, SharingStarted.Eagerly, "Storage")

    val items: StateFlow<List<DownloadItem>> = combine(
        downloads.observeFailed(),
        downloads.observeQueued(),
        downloads.observeDownloading(),
        downloads.observeDownloaded(),
    ) { failed, queued, downloading, downloaded ->
        buildList {
            if (failed.isNotEmpty()) {
                add(DownloadItem.Header("Failed"))
                add(DownloadItem.RetryAll)
                addAll(failed.map { DownloadItem.Failed(it) })
            }
            if (queued.isNotEmpty()) {
                add(DownloadItem.Header("Queued"))
                addAll(queued.map { DownloadItem.Queued(it) })
            }
            if (downloading.isNotEmpty()) {
                add(DownloadItem.Header("Downloading"))
                addAll(downloading.map { DownloadItem.Downloading(it) })
            }
            if (downloaded.isNotEmpty()) {
                downloaded.groupBy { it.podcastTitle }.forEach { (show, episodes) ->
                    val total = episodes.sumOf { it.episode.downloadedBytes }
                    add(DownloadItem.Header("$show · ${Formatters.bytes(total)}"))
                    addAll(episodes.map { DownloadItem.Downloaded(it) })
                }
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status

    fun retry(episodeId: String) {
        viewModelScope.launch { enqueuer.enqueue(episodeId, expedited = true) }
    }

    fun retryAll() {
        viewModelScope.launch {
            val failed = items.value.filterIsInstance<DownloadItem.Failed>()
            failed.forEach { enqueuer.enqueue(it.item.episode.id, expedited = true) }
            _status.value = "Retrying ${failed.size} downloads"
        }
    }

    fun cancel(episodeId: String) {
        viewModelScope.launch {
            enqueuer.cancel(episodeId)
            _status.value = "Download cancelled"
        }
    }

    fun delete(episodeId: String) {
        viewModelScope.launch {
            downloads.reset(episodeId)
            _status.value = "Download deleted"
        }
    }

    fun deleteAll() {
        viewModelScope.launch {
            downloads.downloadedEpisodes().forEach { downloads.reset(it.id) }
            _status.value = "All downloads deleted"
        }
    }

    fun toggleAutoCleanup(enabled: Boolean) {
        viewModelScope.launch { settings.setAutoCleanupPlayed(enabled) }
    }
}
