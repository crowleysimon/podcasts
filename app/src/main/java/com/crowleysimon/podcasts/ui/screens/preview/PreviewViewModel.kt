package com.crowleysimon.podcasts.ui.screens.preview

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.feed.FeedDiscovery
import com.crowleysimon.podcasts.ui.nav.PreviewArgs
import com.crowleysimon.podcasts.work.Refresher
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class PreviewViewModel @Inject constructor(
    private val podcasts: PodcastRepository,
    private val discovery: FeedDiscovery,
    private val refresher: Refresher,
) : ViewModel() {
    private val _args = MutableStateFlow<PreviewArgs?>(null)
    val args: StateFlow<PreviewArgs?> = _args

    private val _title = MutableStateFlow<String?>(null)
    val title: StateFlow<String?> = _title

    private val _author = MutableStateFlow<String?>(null)
    val author: StateFlow<String?> = _author

    private val _description = MutableStateFlow<String?>(null)
    val description: StateFlow<String?> = _description

    private val _artworkUrl = MutableStateFlow<String?>(null)
    val artworkUrl: StateFlow<String?> = _artworkUrl

    private val _siteUrl = MutableStateFlow<String?>(null)
    val siteUrl: StateFlow<String?> = _siteUrl

    private val _episodeCount = MutableStateFlow<Int?>(null)
    val episodeCount: StateFlow<Int?> = _episodeCount

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading

    private val _existingPodcastId = MutableStateFlow<String?>(null)
    val existingPodcastId: StateFlow<String?> = _existingPodcastId

    private var loadJob: Job? = null

    fun load(args: PreviewArgs) {
        loadJob?.cancel()
        _args.value = args
        _title.value = args.title
        _author.value = args.author
        _artworkUrl.value = args.artworkUrl
        _siteUrl.value = args.parsed?.siteUrl
        _description.value = args.parsed?.descriptionHtml
        _episodeCount.value = args.parsed?.episodes?.size ?: args.trackCount
        args.parsed?.let { parsed ->
            if (_title.value == null) _title.value = parsed.title
            if (_author.value == null) _author.value = parsed.author
            if (_artworkUrl.value == null) _artworkUrl.value = parsed.imageUrl
        }
        loadJob = viewModelScope.launch {
            _existingPodcastId.value = podcasts.getPodcastByUrl(args.feedUrl)?.id
            if (args.parsed != null) return@launch
            _loading.value = true
            val discovered = discovery.discover(args.feedUrl)
            if (discovered != null) {
                _title.value = _title.value ?: discovered.parsed.title
                _author.value = _author.value ?: discovered.parsed.author
                _artworkUrl.value = _artworkUrl.value ?: discovered.parsed.imageUrl
                _siteUrl.value = _siteUrl.value ?: discovered.parsed.siteUrl
                _description.value = discovered.parsed.descriptionHtml
                _episodeCount.value = discovered.parsed.episodes.size
            }
            _loading.value = false
        }
    }

    fun subscribe(onSubscribed: (String) -> Unit) {
        val args = _args.value ?: return
        viewModelScope.launch {
            val existing = podcasts.getPodcastByUrl(args.feedUrl)
            if (existing != null) {
                onSubscribed(existing.id)
                return@launch
            }
            val id = podcasts.addPodcast(
                title = _title.value ?: args.feedUrl,
                feedUrl = args.feedUrl,
                siteUrl = _siteUrl.value,
                descriptionHtml = _description.value,
                author = _author.value,
                imageUrl = _artworkUrl.value,
            )
            onSubscribed(id)
            refresher.refreshFeed(id)
        }
    }
}
