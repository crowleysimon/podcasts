package com.crowleysimon.podcasts.ui.screens.queue

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.focus.FocusRequester
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.podcasts.data.QueueListItem
import com.crowleysimon.family.ui.components.ConfirmDialog
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.podcasts.ui.components.HintBar
import com.crowleysimon.podcasts.ui.components.QueueNowPlayingRow
import com.crowleysimon.podcasts.ui.components.QueueRow
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.HardwareKey
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.Screen
import com.crowleysimon.podcasts.R
import androidx.compose.ui.res.pluralStringResource

private sealed interface QueueScreenItem {
    data object Current : QueueScreenItem
    data class UpNext(val item: QueueListItem) : QueueScreenItem
    data object Clear : QueueScreenItem
}

@Composable
fun QueueScreen(
    navigator: Navigator,
    controller: AppController,
    viewModel: QueueViewModel = hiltViewModel(),
) {
    val entries by viewModel.entries.collectAsStateWithLifecycle()
    val current by viewModel.current.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    val listFocus = remember { FocusRequester() }
    val overrideOwner = remember { Any() }

    val upNext = entries.filter { it.episodeId != current?.episodeId }
    val items = buildList {
        if (current != null) add(QueueScreenItem.Current)
        addAll(upNext.map { QueueScreenItem.UpNext(it) })
        if (entries.isNotEmpty()) add(QueueScreenItem.Clear)
    }

    LaunchedEffect(items.size) {
        selectedIndex = selectedIndex.coerceIn(0, items.lastIndex.coerceAtLeast(0))
    }

    SideEffect {
        controller.setKeyOverride(overrideOwner) { key ->
            if (key == HardwareKey.Star) {
                val selected = items.getOrNull(selectedIndex)
                val episodeId = when (selected) {
                    is QueueScreenItem.Current -> current?.episodeId
                    is QueueScreenItem.UpNext -> selected.item.episodeId
                    else -> null
                }
                navigator.push(Screen.QueueMore(episodeId))
                true
            } else {
                false
            }
        }
    }
    DisposableEffect(overrideOwner) {
        onDispose { controller.clearKeyOverride(overrideOwner) }
    }

    fun confirmItem(item: QueueScreenItem) {
        when (item) {
            QueueScreenItem.Current -> navigator.push(Screen.NowPlaying)
            is QueueScreenItem.UpNext -> viewModel.jumpTo(item.item.episodeId)
            QueueScreenItem.Clear -> confirmClear = true
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(
            title = stringResource(R.string.title_queue),
            subtitle = pluralStringResource(R.plurals.queue_episode_count, entries.size, entries.size),
        )
        if (entries.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.queue_empty),
                modifier = Modifier.weight(1f),
            )
        } else {
            DpadList(
                items = items,
                keyOf = { item ->
                    when (item) {
                        QueueScreenItem.Current -> "current"
                        is QueueScreenItem.UpNext -> "upnext:${item.item.episodeId}"
                        QueueScreenItem.Clear -> "clear"
                    }
                },
                selectedIndex = selectedIndex,
                onSelectedIndexChange = { selectedIndex = it },
                onConfirm = ::confirmItem,
                modifier = Modifier.weight(1f),
                focusRequester = listFocus,
            ) { item, focused ->
                // The dialog owns focus while it is open, so the row behind it must not.
                when (item) {
                    QueueScreenItem.Current -> current?.let { item ->
                        QueueNowPlayingRow(
                            item = item,
                            positionMs = playerState.positionMs,
                            focused = focused && !confirmClear,
                            onClick = { navigator.push(Screen.NowPlaying) },
                        )
                    }

                    is QueueScreenItem.UpNext -> QueueRow(
                        item = item.item,
                        focused = focused && !confirmClear,
                        onClick = { viewModel.jumpTo(item.item.episodeId) },
                    )

                    QueueScreenItem.Clear -> FocusableRow(
                        focused = focused && !confirmClear,
                        onClick = { confirmClear = true },
                    ) {
                        Text(
                            text = stringResource(R.string.queue_clear),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
        HintBar(
            hints = buildList {
                if (items.isNotEmpty()) {
                    add(
                        Hint(
                            "OK",
                            stringResource(R.string.hint_choose),
                            { items.getOrNull(selectedIndex)?.let(::confirmItem) },
                        ),
                    )
                }
                add(Hint("#", stringResource(R.string.hint_player), { controller.handleKey(HardwareKey.Pound) }))
                add(Hint("*", stringResource(R.string.hint_more), { controller.handleKey(HardwareKey.Star) }))
            },
        )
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
            },
            onDismiss = { confirmClear = false },
        )
    }
}
