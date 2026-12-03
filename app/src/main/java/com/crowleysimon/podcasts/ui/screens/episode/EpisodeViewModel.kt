package com.crowleysimon.podcasts.ui.screens.episode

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
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.reader.ArticleBlock
import com.crowleysimon.podcasts.reader.ArticleLink
import com.crowleysimon.podcasts.reader.HtmlBlockParser
import com.crowleysimon.podcasts.reader.HtmlSanitizer
import com.crowleysimon.podcasts.reader.LinkCollector
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.ui.format.nowTicker
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class EpisodeViewModel @Inject constructor(
    private val episodes: EpisodeRepository,
    private val podcasts: PodcastRepository,
    chapters: ChapterRepository,
    private val queue: QueueRepository,
    private val downloads: DownloadRepository,
    private val enqueuer: DownloadEnqueuer,
    private val coordinator: PlaybackCoordinator,
    private val connection: PlaybackConnection,
    private val storage: StorageManager,
    private val settings: SettingsStore,
    private val clock: Clock,
) : ViewModel() {
    /** Ticks so relative times age on screen; the clock is the injected one. */
    val now: StateFlow<Long> = nowTicker(clock, intervalMs = 60_000L)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), clock.millis())

    private val _episodeId = MutableStateFlow<String?>(null)

    private val _warning = MutableStateFlow<String?>(null)
    val warning: StateFlow<String?> = _warning

    val episode: StateFlow<EpisodeEntity?> = _episodeId
        .flatMapLatest { id -> if (id == null) flowOf(null) else episodes.observeEpisode(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val podcast: StateFlow<PodcastEntity?> = episode
        .map { it?.podcastId }
        .distinctUntilChanged()
        .flatMapLatest { id -> if (id == null) flowOf(null) else podcasts.observePodcast(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val chapters: StateFlow<List<ChapterEntity>> = _episodeId
        .flatMapLatest { id -> if (id == null) flowOf(emptyList()) else chapters.observeChapters(id) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private data class SanitizedNotes(val html: String, val baseUrl: String?)

    private val sanitizedNotes: StateFlow<SanitizedNotes?> = episode
        .map { entity ->
            entity?.descriptionHtml?.let { html ->
                SanitizedNotes(HtmlSanitizer.sanitize(html, entity.link), entity.link)
            }
        }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val links: StateFlow<List<ArticleLink>> = sanitizedNotes
        .map { notes -> notes?.let { LinkCollector.links(it.html, it.baseUrl) } ?: emptyList() }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val blocks: StateFlow<List<ArticleBlock>> = sanitizedNotes
        .map { notes -> notes?.let { HtmlBlockParser.parse(it.html, it.baseUrl) } ?: emptyList() }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val queued: StateFlow<Boolean> =
        combine(_episodeId, queue.observeQueueEntries()) { id, entries ->
            entries.any { it.episodeId == id }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val playerState: StateFlow<PlayerState> = connection.state

    fun observe(episodeId: String) {
        if (_episodeId.value != episodeId) _warning.value = null
        _episodeId.value = episodeId
    }

    fun play() {
        val id = _episodeId.value ?: return
        viewModelScope.launch { coordinator.playEpisode(id) }
    }

    fun togglePlayPause() {
        viewModelScope.launch { coordinator.togglePlayPause() }
    }

    fun addToQueue() {
        val id = _episodeId.value ?: return
        viewModelScope.launch { coordinator.addToQueue(id) }
    }

    fun playNext() {
        val id = _episodeId.value ?: return
        viewModelScope.launch { coordinator.playNext(id) }
    }

    fun removeFromQueue() {
        val id = _episodeId.value ?: return
        viewModelScope.launch { coordinator.removeFromQueue(id) }
    }

    fun moveToTop() {
        val id = _episodeId.value ?: return
        viewModelScope.launch { coordinator.moveToTop(id) }
    }

    fun download() {
        val id = _episodeId.value ?: return
        _warning.value = null
        viewModelScope.launch {
            enqueuer.enqueue(id, expedited = true)
            if (storage.isOverCapWithOnlyUnplayed(settings.storageCapBytes.first())) {
                _warning.value = "Storage cap reached — the download will continue anyway"
            }
        }
    }

    fun deleteDownload() {
        val id = _episodeId.value ?: return
        _warning.value = null
        viewModelScope.launch { downloads.reset(id) }
    }

    fun setPlayed(played: Boolean) {
        val id = _episodeId.value ?: return
        viewModelScope.launch { coordinator.markPlayed(id, played) }
    }

    fun seekToChapter(startMs: Long) {
        val id = _episodeId.value ?: return
        viewModelScope.launch { coordinator.seekToChapter(id, startMs) }
    }

    fun setSpeed(speed: Float) {
        viewModelScope.launch { coordinator.setSpeed(speed) }
    }

    fun setSleepTimer(preset: com.crowleysimon.podcasts.playback.SleepTimerPreset) {
        viewModelScope.launch { coordinator.setSleepTimer(preset) }
    }
}
