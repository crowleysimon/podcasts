package com.crowleysimon.podcasts.ui.screens.settings

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.ImageLoader
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.crowleysimon.podcasts.diagnostics.DiagnosticsExporter
import com.crowleysimon.podcasts.notifications.NotificationPermission
import com.crowleysimon.podcasts.playback.PLAYBACK_SPEED_PRESETS
import com.crowleysimon.podcasts.settings.HintBarStyle
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.settings.ThemeMode
import com.crowleysimon.podcasts.work.RefreshScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settings: SettingsStore,
    private val downloads: DownloadRepository,
    private val imageLoader: ImageLoader,
    private val scheduler: RefreshScheduler,
    private val permission: NotificationPermission,
    private val diagnostics: DiagnosticsExporter,
    private val log: DiagnosticLog = DiagnosticLog.NoOp,
    private val clock: Clock,
) : ViewModel() {
    private val systemPermissionGranted = MutableStateFlow(permission.isGranted())

    val notificationsBlocked: StateFlow<Boolean> = combine(
        settings.notificationsEnabled,
        systemPermissionGranted,
    ) { enabled, granted ->
        !enabled && !granted
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val themeMode: StateFlow<ThemeMode> = settings.themeMode
        .stateIn(viewModelScope, SharingStarted.Eagerly, ThemeMode.SYSTEM)

    val refreshInterval: StateFlow<Int> = settings.refreshIntervalMinutes
        .stateIn(viewModelScope, SharingStarted.Eagerly, 60)

    val wifiOnly: StateFlow<Boolean> = settings.wifiOnly
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val notificationsEnabled: StateFlow<Boolean> = settings.notificationsEnabled
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val autoDownloadCount: StateFlow<Int> = settings.autoDownloadCount
        .stateIn(viewModelScope, SharingStarted.Eagerly, 3)

    val autoCleanupPlayed: StateFlow<Boolean> = settings.autoCleanupPlayed
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)

    val smartDownload: StateFlow<Boolean> = settings.smartDownload
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val hintBarStyle: StateFlow<HintBarStyle> = settings.hintBarStyle
        .stateIn(viewModelScope, SharingStarted.Eagerly, HintBarStyle.DEFAULT)

    val canFollowFamily: StateFlow<Boolean> =
        combine(settings.isFamilyPreferencesAvailable, settings.hasAppearanceOverride) { available, hasOverride ->
            available && hasOverride
        }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val storageCapBytes: StateFlow<Long> = settings.storageCapBytes
        .stateIn(viewModelScope, SharingStarted.Eagerly, 2L * 1024 * 1024 * 1024)

    val defaultSpeed: StateFlow<Float> = settings.defaultSpeed
        .stateIn(viewModelScope, SharingStarted.Eagerly, 1.0f)

    val skipSilence: StateFlow<Boolean> = settings.skipSilence
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val volumeBoost: StateFlow<Boolean> = settings.volumeBoost
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val skipBackSeconds: StateFlow<Int> = settings.skipBackSeconds
        .stateIn(viewModelScope, SharingStarted.Eagerly, SettingsStore.DEFAULT_SKIP_BACK_SECONDS)

    val skipForwardSeconds: StateFlow<Int> = settings.skipForwardSeconds
        .stateIn(viewModelScope, SharingStarted.Eagerly, SettingsStore.DEFAULT_SKIP_FORWARD_SECONDS)

    val storagePaused: StateFlow<Boolean> = combine(
        downloads.observeDownloaded(),
        settings.storageCapBytes,
    ) { downloaded, cap ->
        downloaded.sumOf { it.episode.downloadedBytes } > cap && downloaded.none { it.episode.played }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _cacheSize = MutableStateFlow(0L)
    val cacheSize: StateFlow<Long> = _cacheSize

    private val _status = MutableStateFlow<String?>(null)
    val status: StateFlow<String?> = _status

    private val _statusOk = MutableStateFlow(true)
    val statusOk: StateFlow<Boolean> = _statusOk

    init {
        refreshCacheSize()
    }

    fun cycleTheme(direction: Int = 1) {
        clearStatus()
        viewModelScope.launch {
            settings.setThemeMode(neighbour(ThemeMode.entries, themeMode.value, direction))
        }
    }

    fun cycleRefreshInterval(direction: Int = 1) {
        clearStatus()
        viewModelScope.launch {
            val values = listOf(15, 30, 60, 120, 240, 480, 720, 1440)
            settings.setRefreshIntervalMinutes(neighbour(values, refreshInterval.value, direction))
            scheduler.schedulePeriodic()
        }
    }

    fun toggleWifiOnly() {
        clearStatus()
        viewModelScope.launch {
            settings.setWifiOnly(!wifiOnly.value)
            scheduler.schedulePeriodic()
        }
    }

    fun setWifiOnly(enabled: Boolean) {
        if (enabled == wifiOnly.value) return
        toggleWifiOnly()
    }

    fun setNotificationsEnabled(enabled: Boolean) {
        clearStatus()
        viewModelScope.launch { settings.setNotificationsEnabled(enabled) }
    }

    fun refreshSystemPermission() {
        systemPermissionGranted.value = permission.isGranted()
    }

    fun cycleAutoDownloadCount(direction: Int = 1) {
        clearStatus()
        viewModelScope.launch {
            val values = listOf(1, 3, 5, 10)
            settings.setAutoDownloadCount(neighbour(values, autoDownloadCount.value, direction))
        }
    }

    fun toggleAutoCleanupPlayed() {
        clearStatus()
        viewModelScope.launch { settings.setAutoCleanupPlayed(!autoCleanupPlayed.value) }
    }

    fun setAutoCleanupPlayed(enabled: Boolean) {
        if (enabled == autoCleanupPlayed.value) return
        toggleAutoCleanupPlayed()
    }

    fun toggleSmartDownload() {
        clearStatus()
        viewModelScope.launch { settings.setSmartDownload(!smartDownload.value) }
    }

    fun setSmartDownload(enabled: Boolean) {
        if (enabled == smartDownload.value) return
        toggleSmartDownload()
    }

    fun cycleHintBarStyle(direction: Int = 1) {
        clearStatus()
        viewModelScope.launch {
            settings.setHintBarStyle(
                neighbour(HintBarStyle.entries.toList(), hintBarStyle.value, direction),
            )
        }
    }

    fun clearAppearanceOverrides() {
        clearStatus()
        viewModelScope.launch { settings.clearAppearanceOverrides() }
    }

    fun cycleStorageCap(direction: Int = 1) {
        clearStatus()
        viewModelScope.launch {
            val values = listOf(
                500L * 1024 * 1024,
                1024L * 1024 * 1024,
                2048L * 1024 * 1024,
                4096L * 1024 * 1024,
                8192L * 1024 * 1024,
            )
            settings.setStorageCapBytes(neighbour(values, storageCapBytes.value, direction))
        }
    }

    fun cycleDefaultSpeed(direction: Int = 1) {
        clearStatus()
        viewModelScope.launch {
            val values = PLAYBACK_SPEED_PRESETS
            val current = values.firstOrNull { it == defaultSpeed.value } ?: values.first()
            settings.setDefaultSpeed(neighbour(values, current, direction))
        }
    }

    fun toggleSkipSilence() {
        clearStatus()
        viewModelScope.launch { settings.setSkipSilence(!skipSilence.value) }
    }

    fun setSkipSilence(enabled: Boolean) {
        if (enabled == skipSilence.value) return
        toggleSkipSilence()
    }

    fun toggleVolumeBoost() {
        clearStatus()
        viewModelScope.launch { settings.setVolumeBoost(!volumeBoost.value) }
    }

    fun setVolumeBoost(enabled: Boolean) {
        if (enabled == volumeBoost.value) return
        toggleVolumeBoost()
    }

    fun cycleSkipBack(direction: Int = 1) {
        clearStatus()
        viewModelScope.launch {
            settings.setSkipBackSeconds(neighbour(SKIP_VALUES, skipBackSeconds.value, direction))
        }
    }

    fun cycleSkipForward(direction: Int = 1) {
        clearStatus()
        viewModelScope.launch {
            settings.setSkipForwardSeconds(neighbour(SKIP_VALUES, skipForwardSeconds.value, direction))
        }
    }

    private fun <T> neighbour(values: List<T>, current: T, direction: Int): T {
        val index = values.indexOf(current).coerceAtLeast(0)
        val step = if (direction < 0) -1 else 1
        return values[(index + step + values.size) % values.size]
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            _cacheSize.value = withContext(Dispatchers.IO) {
                imageLoader.diskCache?.size ?: 0L
            }
        }
    }

    fun clearCache() {
        clearStatus()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                imageLoader.diskCache?.clear()
            }
            _cacheSize.value = 0L
            _status.value = "Cache cleared"
        }
    }

    fun suggestedLogFileName(): String =
        "podcasts-logs-${LOG_FILE_TIME.format(clock.instant().atZone(clock.zone))}.txt"

    fun exportLogs(resolver: ContentResolver, uri: Uri) {
        clearStatus()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val report = diagnostics.generate()
                    val stream = resolver.openOutputStream(uri)
                        ?: error("Could not open output")
                    stream.bufferedWriter(Charsets.UTF_8).use { it.write(report) }
                    report.length
                }
            }
            result
                .onSuccess { chars ->
                    log.info("diagnostics", "Exported logs (${chars} chars) to $uri")
                    _statusOk.value = true
                    _status.value = "Logs exported"
                }
                .onFailure { throwable ->
                    log.error("diagnostics", "Failed to export logs to $uri", throwable)
                    _statusOk.value = false
                    _status.value = "Export failed"
                }
        }
    }

    private fun clearStatus() {
        _status.value = null
        _statusOk.value = true
    }

    private companion object {
        val SKIP_VALUES = listOf(5, 10, 15, 30, 45, 60)
        val LOG_FILE_TIME: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.US)
    }
}
