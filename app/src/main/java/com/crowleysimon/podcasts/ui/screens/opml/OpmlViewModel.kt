package com.crowleysimon.podcasts.ui.screens.opml

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.crowleysimon.podcasts.feed.OpmlExporter
import com.crowleysimon.podcasts.feed.OpmlFeed
import com.crowleysimon.podcasts.feed.OpmlImporter
import com.crowleysimon.podcasts.work.RefreshScheduler
import com.crowleysimon.podcasts.work.Refresher
import com.crowleysimon.podcasts.work.displayText
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class OpmlViewModel @Inject constructor(
    private val importer: OpmlImporter,
    private val exporter: OpmlExporter,
    private val scheduler: RefreshScheduler,
    private val refresher: Refresher,
    private val log: DiagnosticLog = DiagnosticLog.NoOp,
) : ViewModel() {
    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status

    private val _statusOk = MutableStateFlow(true)
    val statusOk: StateFlow<Boolean> = _statusOk

    private val _failedFeeds = MutableStateFlow<List<OpmlFeed>>(emptyList())
    val failedFeeds: StateFlow<List<OpmlFeed>> = _failedFeeds

    private var statusClearJob: Job? = null

    fun refreshNow() {
        viewModelScope.launch {
            cancelPendingStatusClear()
            _statusOk.value = true
            _status.value = "Refreshing…"
            val summary = refresher.refreshAll()
            setTerminalStatus(summary.failedPodcasts == 0, summary.displayText())
        }
    }

    fun import(resolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            cancelPendingStatusClear()
            val summary = withContext(Dispatchers.IO) {
                runCatching {
                    val xml = resolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        ?: error("Could not read file")
                    importer.import(xml)
                }
            }
            summary
                .onSuccess {
                    scheduler.refreshNow()
                    _failedFeeds.value = it.failedFeeds
                    log.info(
                        "opml",
                        "OPML import finished: ${it.added} added, ${it.duplicates} duplicate, ${it.failed} failed",
                    )
                    setTerminalStatus(true, "${it.added} added, ${it.duplicates} already subscribed, ${it.failed} failed")
                }
                .onFailure {
                    log.error("opml", "OPML import failed", it)
                    setTerminalStatus(false, "Import failed")
                }
        }
    }

    fun retry(feed: OpmlFeed) {
        viewModelScope.launch {
            cancelPendingStatusClear()
            _statusOk.value = true
            _status.value = "Retrying ${feed.title}…"
            val result = runCatching { importer.retry(feed) }
                .onFailure { if (it is CancellationException) throw it }
            result
                .onSuccess { added ->
                    if (added) {
                        scheduler.refreshNow()
                        _failedFeeds.value = _failedFeeds.value.filterNot { it.xmlUrl == feed.xmlUrl }
                        setTerminalStatus(true, "Added ${feed.title}")
                    } else {
                        setTerminalStatus(false, "Could not add ${feed.title}")
                    }
                }
                .onFailure {
                    log.error("opml", "Retry failed for ${feed.title} (${feed.xmlUrl})", it)
                    setTerminalStatus(false, "Retry failed")
                }
        }
    }

    fun export(resolver: ContentResolver, uri: Uri) {
        viewModelScope.launch {
            cancelPendingStatusClear()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val xml = exporter.export()
                    resolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(xml) }
                        ?: error("Could not write file")
                }
            }
            result
                .onSuccess {
                    setTerminalStatus(true, "Exported subscriptions")
                }
                .onFailure {
                    log.error("opml", "OPML export failed", it)
                    setTerminalStatus(false, "Export failed")
                }
        }
    }

    private fun cancelPendingStatusClear() {
        statusClearJob?.cancel()
        statusClearJob = null
    }

    private fun setTerminalStatus(ok: Boolean, message: String) {
        cancelPendingStatusClear()
        _statusOk.value = ok
        _status.value = message
        statusClearJob = viewModelScope.launch {
            delay(STATUS_CLEAR_DELAY_MS)
            _status.value = null
        }
    }

    private companion object {
        const val STATUS_CLEAR_DELAY_MS = 5_000L
    }
}
