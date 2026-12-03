package com.crowleysimon.podcasts.ui.screens.addurl

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.feed.FeedDiscovery
import com.crowleysimon.podcasts.network.FeedUrl
import com.crowleysimon.podcasts.ui.nav.PreviewArgs
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class AddUrlViewModel @Inject constructor(
    private val discovery: FeedDiscovery,
    private val podcasts: PodcastRepository,
) : ViewModel() {
    private val _url = MutableStateFlow("")
    val url: StateFlow<String> = _url

    private val _status = MutableStateFlow<AddUrlStatus?>(null)
    val status: StateFlow<AddUrlStatus?> = _status

    private val _previewArgs = MutableStateFlow<PreviewArgs?>(null)
    val previewArgs: StateFlow<PreviewArgs?> = _previewArgs

    private val _existingPodcastId = MutableStateFlow<String?>(null)
    val existingPodcastId: StateFlow<String?> = _existingPodcastId

    private var fetchJob: Job? = null

    fun setUrl(value: String) {
        if (value == _url.value) return
        fetchJob?.cancel()
        fetchJob = null
        _url.value = value
        _status.value = null
        _previewArgs.value = null
        _existingPodcastId.value = null
    }

    fun submit() {
        val target = _url.value.trim()
        if (target.isEmpty()) return
        fetchJob?.cancel()
        fetchJob = null
        if (!FeedUrl.isHttps(target)) {
            _status.value = AddUrlStatus.HttpsRequired
            return
        }
        fetchJob = viewModelScope.launch {
            _status.value = AddUrlStatus.Fetching
            val discovered = discovery.discover(target)
            if (discovered == null) {
                _status.value = AddUrlStatus.LoadFailed
                return@launch
            }
            val existing = podcasts.getPodcastByUrl(discovered.feedUrl)
            _existingPodcastId.value = existing?.id
            _previewArgs.value = PreviewArgs(
                feedUrl = discovered.feedUrl,
                title = discovered.parsed.title,
                author = discovered.parsed.author,
                artworkUrl = discovered.parsed.imageUrl,
                parsed = discovered.parsed,
            )
            _status.value = null
        }
    }
}
