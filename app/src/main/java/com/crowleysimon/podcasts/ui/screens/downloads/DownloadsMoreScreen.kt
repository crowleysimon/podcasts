package com.crowleysimon.podcasts.ui.screens.downloads

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.family.ui.components.ConfirmDialog
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor
import com.crowleysimon.podcasts.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class DownloadsMoreViewModel @Inject constructor(
    settings: SettingsStore,
) : ViewModel() {
    val autoCleanup: StateFlow<Boolean> = settings.autoCleanupPlayed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)
}

private data class DownloadsAction(val key: String, val label: String, val action: () -> Unit)

@Composable
fun DownloadsMoreScreen(
    onClose: () -> Unit,
    episodeId: String? = null,
    downloadsViewModel: DownloadsViewModel = hiltViewModel(),
    viewModel: DownloadsMoreViewModel = hiltViewModel(),
) {
    val autoCleanup by viewModel.autoCleanup.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var confirmDeleteEpisode by remember { mutableStateOf(false) }

    val actions = buildList {
        add(
            DownloadsAction(
                "cleanup",
                stringResource(
                    R.string.settings_auto_cleanup,
                    stringResource(if (autoCleanup) R.string.common_on else R.string.common_off),
                ),
                {
                    downloadsViewModel.toggleAutoCleanup(!autoCleanup)
                },
            ),
        )
        add(DownloadsAction("delete", stringResource(R.string.downloads_delete_all), { confirmDeleteAll = true }))
        // Appended after the screen-wide actions so their numbering stays stable;
        // the row this screen was opened from gets its own delete at the end.
        if (episodeId != null) {
            add(
                DownloadsAction(
                    "deleteEpisode",
                    stringResource(R.string.episode_download_delete),
                    { confirmDeleteEpisode = true },
                ),
            )
        }
    }

    val indexed = actions.withIndex().toList()

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.title_downloads_options))
        DpadList(
            items = indexed,
            keyOf = { it.value.key },
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            onConfirm = { it.value.action() },
            modifier = Modifier.weight(1f),
            numberedItems = indexed.size.coerceAtMost(9),
        ) { entry, focused ->
            val (index, item) = entry
            // The dialog owns focus while it is open, so the row behind it must not.
            FocusableRow(
                focused = focused && !confirmDeleteAll && !confirmDeleteEpisode,
                onClick = item.action,
                shortcutNumber = shortcutNumberFor(index),
                hideShortcutSemantics = true,
            ) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (item.key == "delete" || item.key == "deleteEpisode") {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.numberedSemantics(index, item.label),
                )
            }
        }
        HintBar(hints = emptyList())
    }

    if (confirmDeleteAll) {
        ConfirmDialog(
            title = stringResource(R.string.downloads_delete_all),
            message = stringResource(R.string.downloads_delete_all_message),
            confirmLabel = stringResource(R.string.downloads_delete_all_confirm),
            cancelLabel = stringResource(R.string.common_cancel),
            onConfirm = {
                confirmDeleteAll = false
                downloadsViewModel.deleteAll()
                onClose()
            },
            onDismiss = { confirmDeleteAll = false },
        )
    }

    if (confirmDeleteEpisode && episodeId != null) {
        ConfirmDialog(
            title = stringResource(R.string.episode_download_delete),
            message = stringResource(R.string.episode_download_delete_message),
            confirmLabel = stringResource(R.string.episode_download_delete_confirm),
            cancelLabel = stringResource(R.string.common_cancel),
            onConfirm = {
                confirmDeleteEpisode = false
                downloadsViewModel.delete(episodeId)
                onClose()
            },
            onDismiss = { confirmDeleteEpisode = false },
        )
    }
}
