package com.crowleysimon.podcasts.ui.screens.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.core.content.ContextCompat
import com.crowleysimon.podcasts.R
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.podcasts.playback.PlaybackCapabilities
import com.crowleysimon.podcasts.settings.HintBarStyle
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.podcasts.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.podcasts.ui.format.Formatters
import com.crowleysimon.podcasts.ui.theme.LocalPodcastsAccents

private data class SettingsRow(
    val key: String,
    val text: String,
    val action: (() -> Unit)?,
    val error: Boolean = false,
    val adjust: ((Int) -> Unit)? = null,
)

@Composable
fun SettingsScreen(
    onClose: () -> Unit,
    onStats: () -> Unit,
    onLicences: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
    val hintBarStyle by viewModel.hintBarStyle.collectAsStateWithLifecycle()
    val refreshInterval by viewModel.refreshInterval.collectAsStateWithLifecycle()
    val wifiOnly by viewModel.wifiOnly.collectAsStateWithLifecycle()
    val notificationsEnabled by viewModel.notificationsEnabled.collectAsStateWithLifecycle()
    val autoDownloadCount by viewModel.autoDownloadCount.collectAsStateWithLifecycle()
    val autoCleanupPlayed by viewModel.autoCleanupPlayed.collectAsStateWithLifecycle()
    val smartDownload by viewModel.smartDownload.collectAsStateWithLifecycle()
    val storageCapBytes by viewModel.storageCapBytes.collectAsStateWithLifecycle()
    val defaultSpeed by viewModel.defaultSpeed.collectAsStateWithLifecycle()
    val skipSilence by viewModel.skipSilence.collectAsStateWithLifecycle()
    val volumeBoost by viewModel.volumeBoost.collectAsStateWithLifecycle()
    val skipBackSeconds by viewModel.skipBackSeconds.collectAsStateWithLifecycle()
    val skipForwardSeconds by viewModel.skipForwardSeconds.collectAsStateWithLifecycle()
    val storagePaused by viewModel.storagePaused.collectAsStateWithLifecycle()
    val cacheSize by viewModel.cacheSize.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val statusOk by viewModel.statusOk.collectAsStateWithLifecycle()
    val notificationsBlocked by viewModel.notificationsBlocked.collectAsStateWithLifecycle()
    val canFollowFamily by viewModel.canFollowFamily.collectAsStateWithLifecycle()

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshSystemPermission()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> viewModel.setNotificationsEnabled(granted) }

    val exportLogsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        uri?.let { viewModel.exportLogs(context.contentResolver, it) }
    }

    val toggleNotifications = {
        when {
            notificationsEnabled -> viewModel.setNotificationsEnabled(false)
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED -> viewModel.setNotificationsEnabled(true)

            else -> notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val versionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "?"
    }

    val rows = buildList {
        val hintBarStyleLabel = when (hintBarStyle) {
            HintBarStyle.DEFAULT -> stringResource(R.string.hint_style_default)
            HintBarStyle.COMPACT -> stringResource(R.string.hint_style_compact)
            HintBarStyle.OFF -> stringResource(R.string.common_off)
        }
        if (notificationsBlocked) {
            add(
                SettingsRow(
                    "system-notifications",
                    stringResource(R.string.settings_notifications_blocked),
                    {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = "package:${context.packageName}".toUri()
                            },
                        )
                    },
                    error = true,
                ),
            )
        }
        add(
            SettingsRow(
                "theme",
                stringResource(R.string.settings_theme, themeMode.label),
                viewModel::cycleTheme,
            ) { d -> viewModel.cycleTheme(d) },
        )
        add(
            SettingsRow(
                "hintbar",
                stringResource(R.string.settings_hint_bar, hintBarStyleLabel),
                viewModel::cycleHintBarStyle,
            ) { d -> viewModel.cycleHintBarStyle(d) },
        )
        add(
            SettingsRow(
                "refresh",
                stringResource(R.string.settings_refresh_interval, refreshInterval),
                viewModel::cycleRefreshInterval,
            ) { d -> viewModel.cycleRefreshInterval(d) },
        )
        add(
            SettingsRow("wifi", stringResource(R.string.settings_wifi_only, onOff(wifiOnly)), viewModel::toggleWifiOnly) { d ->
                viewModel.setWifiOnly(d > 0)
            },
        )
        add(
            SettingsRow(
                "notifications",
                stringResource(R.string.settings_notifications, onOff(notificationsEnabled)),
                toggleNotifications,
            ) { d ->
                if (d > 0 && !notificationsEnabled) {
                    toggleNotifications()
                } else if (d < 0 && notificationsEnabled) {
                    viewModel.setNotificationsEnabled(false)
                }
            },
        )
        add(
            SettingsRow(
                "autodownload",
                stringResource(R.string.settings_auto_download_count, autoDownloadCount),
                viewModel::cycleAutoDownloadCount,
            ) { d -> viewModel.cycleAutoDownloadCount(d) },
        )
        add(
            SettingsRow(
                "cleanup",
                stringResource(R.string.settings_auto_cleanup, onOff(autoCleanupPlayed)),
                viewModel::toggleAutoCleanupPlayed,
            ) { d -> viewModel.setAutoCleanupPlayed(d > 0) },
        )
        add(
            SettingsRow(
                "smartdownload",
                stringResource(R.string.settings_smart_download, onOff(smartDownload)),
                viewModel::toggleSmartDownload,
            ) { d -> viewModel.setSmartDownload(d > 0) },
        )
        add(
            SettingsRow(
                "cap",
                stringResource(R.string.settings_storage_cap, Formatters.bytes(storageCapBytes)),
                viewModel::cycleStorageCap,
            ) { d -> viewModel.cycleStorageCap(d) },
        )
        add(
            SettingsRow("speed", stringResource(R.string.settings_default_speed, defaultSpeed), viewModel::cycleDefaultSpeed) { d ->
                viewModel.cycleDefaultSpeed(d)
            },
        )
        add(
            SettingsRow(
                "skipback",
                stringResource(R.string.settings_skip_back, skipBackSeconds),
                viewModel::cycleSkipBack,
            ) { d ->
                viewModel.cycleSkipBack(d)
            },
        )
        add(
            SettingsRow(
                "skipforward",
                stringResource(R.string.settings_skip_forward, skipForwardSeconds),
                viewModel::cycleSkipForward,
            ) { d ->
                viewModel.cycleSkipForward(d)
            },
        )
        if (PlaybackCapabilities.SKIP_SILENCE_SUPPORTED) {
            add(
                SettingsRow("silence", stringResource(R.string.settings_skip_silence, onOff(skipSilence)), viewModel::toggleSkipSilence) { d ->
                    viewModel.setSkipSilence(d > 0)
                },
            )
        }
        if (PlaybackCapabilities.VOLUME_BOOST_SUPPORTED) {
            add(
                SettingsRow("boost", stringResource(R.string.settings_volume_boost, onOff(volumeBoost)), viewModel::toggleVolumeBoost) { d ->
                    viewModel.setVolumeBoost(d > 0)
                },
            )
        }
        add(
            SettingsRow(
                "cache",
                stringResource(R.string.settings_clear_cache, Formatters.bytes(cacheSize)),
                viewModel::clearCache,
            ),
        )
        add(
            SettingsRow(
                "export_logs",
                stringResource(R.string.settings_export_logs),
                { exportLogsLauncher.launch(viewModel.suggestedLogFileName()) },
            ),
        )
        add(SettingsRow("stats", stringResource(R.string.title_stats), onStats))
        add(SettingsRow("licences", stringResource(R.string.title_licences), onLicences))
        add(SettingsRow("version", stringResource(R.string.settings_version, versionName), null))
        if (canFollowFamily) {
            add(
                SettingsRow(
                    "follow_family",
                    stringResource(R.string.settings_follow_family),
                    viewModel::clearAppearanceOverrides,
                ),
            )
        }
    }
    var selected by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(rows.size) {
        if (selected >= rows.size) {
            selected = (rows.size - 1).coerceAtLeast(0)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.title_settings))
        if (storagePaused) {
            Text(
                text = stringResource(R.string.settings_download_paused),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
        DpadList(
            items = rows,
            keyOf = { it.key },
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            onConfirm = { it.action?.invoke() },
            modifier = Modifier.weight(1f),
            onHorizontal = { direction ->
                val adjust = rows.getOrNull(selected)?.adjust
                adjust?.invoke(direction)
                adjust != null
            },
        ) { item, focused ->
            FocusableRow(focused = focused, onClick = item.action) {
                Text(
                    text = item.text,
                    style = if (item.error) {
                        MaterialTheme.typography.bodySmall
                    } else {
                        MaterialTheme.typography.bodyLarge
                    },
                    color = if (item.error) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        }
        status?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = if (statusOk) {
                    LocalPodcastsAccents.current.success
                } else {
                    MaterialTheme.colorScheme.error
                },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
        val adjust = rows.getOrNull(selected)?.adjust
        HintBar(
            hints = if (adjust != null) {
                listOf(Hint("◀▶", stringResource(R.string.hint_adjust), { adjust(1) }))
            } else {
                emptyList()
            },
        )
    }
}

@Composable
private fun onOff(enabled: Boolean): String =
    stringResource(if (enabled) R.string.common_on else R.string.common_off)
