package com.crowleysimon.podcasts.ui.screens.queue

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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.family.ui.components.ConfirmDialog
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.Screen
import com.crowleysimon.podcasts.R

private data class QueueAction(val key: String, val label: String, val action: () -> Unit)

@Composable
fun QueueMoreScreen(
    episodeId: String?,
    navigator: Navigator,
    onClose: () -> Unit,
    viewModel: QueueViewModel = hiltViewModel(),
) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    var confirmMarkAllPlayedAndClear by remember { mutableStateOf(false) }
    val dialogOpen = confirmClear || confirmMarkAllPlayedAndClear
    val entry = entries.firstOrNull { it.episodeId == episodeId }

    val actions = if (entry == null) {
        listOf(
            QueueAction("clear", stringResource(R.string.queue_clear), { confirmClear = true }),
            QueueAction("played", stringResource(R.string.queue_mark_all_played_and_clear), { confirmMarkAllPlayedAndClear = true }),
        )
    } else {
        listOf(
            QueueAction("next", stringResource(R.string.queue_play_next), { viewModel.playNext(entry.episodeId) }),
            QueueAction("up", stringResource(R.string.queue_move_up), { viewModel.moveUp(entry.episodeId) }),
            QueueAction("down", stringResource(R.string.queue_move_down), { viewModel.moveDown(entry.episodeId) }),
            QueueAction("remove", stringResource(R.string.queue_remove), { viewModel.remove(entry.episodeId) }),
            QueueAction("top", stringResource(R.string.queue_add_to_top), { viewModel.moveToTop(entry.episodeId) }),
            QueueAction("open", stringResource(R.string.action_open_episode), { navigator.push(Screen.Episode(entry.episodeId)) }),
        )
    }

    val indexed = actions.withIndex().toList()

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.title_queue_options))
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
            FocusableRow(
                focused = focused && !dialogOpen,
                onClick = item.action,
                shortcutNumber = shortcutNumberFor(index),
                hideShortcutSemantics = true,
            ) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (item.key == "remove" || item.key == "clear" || item.key == "played") {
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

    if (confirmClear) {
        ConfirmDialog(
            title = stringResource(R.string.queue_clear),
            message = stringResource(R.string.queue_clear_message),
            confirmLabel = stringResource(R.string.queue_clear_confirm),
            cancelLabel = stringResource(R.string.common_cancel),
            onConfirm = {
                confirmClear = false
                viewModel.clear()
                onClose()
            },
            onDismiss = { confirmClear = false },
        )
    }

    if (confirmMarkAllPlayedAndClear) {
        ConfirmDialog(
            title = stringResource(R.string.queue_mark_all_played_and_clear),
            message = stringResource(R.string.queue_mark_all_played_and_clear_message),
            confirmLabel = stringResource(R.string.queue_mark_all_played_and_clear_confirm),
            cancelLabel = stringResource(R.string.common_cancel),
            onConfirm = {
                confirmMarkAllPlayedAndClear = false
                viewModel.markAllPlayedAndClear()
                onClose()
            },
            onDismiss = { confirmMarkAllPlayedAndClear = false },
        )
    }
}
