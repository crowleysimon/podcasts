package com.crowleysimon.podcasts.ui.screens.show

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.family.ui.components.ConfirmDialog
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor
import com.crowleysimon.podcasts.R

private data class ShowAction(val key: String, val label: String, val action: () -> Unit)

@Composable
fun ShowMoreScreen(
    podcastId: String,
    onClose: () -> Unit,
    onUnsubscribed: () -> Unit,
    viewModel: ShowViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val podcast by viewModel.podcast.collectAsStateWithLifecycle()
    var confirmMarkAllPlayed by remember { mutableStateOf(false) }
    var confirmUnsubscribe by remember { mutableStateOf(false) }
    var selected by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(podcastId) { viewModel.observe(podcastId) }

    val current = podcast ?: return
    val nextCount = ShowViewModel.nextAutoDownloadCount(current.autoDownloadCount)
    val shareFeedLabel = stringResource(R.string.action_share_feed)
    val actions = listOf(
        ShowAction("refresh", stringResource(R.string.show_more_refresh), { viewModel.refreshNow() }),
        ShowAction(
            "autodownload",
            if (current.autoDownload) {
                stringResource(R.string.show_more_auto_download_on, current.autoDownloadCount)
            } else {
                stringResource(R.string.show_more_auto_download_off, nextCount)
            },
            { viewModel.cycleAutoDownload() },
        ),
        ShowAction(
            "notify",
            stringResource(
                R.string.show_more_notify,
                stringResource(if (current.notifyNewEpisodes) R.string.common_on else R.string.common_off),
            ),
            { viewModel.toggleNotify() },
        ),
        ShowAction("skipintro", stringResource(R.string.show_more_skip_intro, skipLabel(current.skipFirstMs)), { viewModel.cycleSkipFirst() }),
        ShowAction("skipoutro", stringResource(R.string.show_more_skip_outro, skipLabel(current.skipLastMs)), { viewModel.cycleSkipLast() }),
        ShowAction("mark", stringResource(R.string.show_more_mark_all_played), { confirmMarkAllPlayed = true }),
        ShowAction("unsubscribe", stringResource(R.string.action_unsubscribe), { confirmUnsubscribe = true }),
        ShowAction(
            "website",
            stringResource(R.string.action_open_website),
            {
                val url = current.siteUrl ?: current.feedUrl
                context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
            },
        ),
        ShowAction(
            "share",
            shareFeedLabel,
            {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, current.feedUrl)
                }
                context.startActivity(Intent.createChooser(intent, shareFeedLabel))
            },
        ),
    )

    val indexed = actions.withIndex().toList()

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.title_show_options), subtitle = current.title)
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
                focused = focused && !confirmMarkAllPlayed && !confirmUnsubscribe,
                onClick = item.action,
                shortcutNumber = shortcutNumberFor(index),
                hideShortcutSemantics = true,
            ) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.numberedSemantics(index, item.label),
                )
            }
        }
        HintBar(hints = emptyList())
    }

    if (confirmMarkAllPlayed) {
        ConfirmDialog(
            title = stringResource(R.string.show_more_mark_all_played),
            message = stringResource(R.string.show_more_mark_all_played_message, current.title),
            confirmLabel = stringResource(R.string.show_more_mark_all_played_confirm),
            cancelLabel = stringResource(R.string.common_cancel),
            onConfirm = {
                confirmMarkAllPlayed = false
                viewModel.markAllPlayed()
            },
            onDismiss = { confirmMarkAllPlayed = false },
        )
    }

    if (confirmUnsubscribe) {
        ConfirmDialog(
            title = stringResource(R.string.action_unsubscribe),
            message = stringResource(R.string.show_more_unsubscribe_message, current.title),
            confirmLabel = stringResource(R.string.action_unsubscribe),
            cancelLabel = stringResource(R.string.common_cancel),
            onConfirm = {
                confirmUnsubscribe = false
                viewModel.unsubscribe(onUnsubscribed)
            },
            onDismiss = { confirmUnsubscribe = false },
        )
    }
}

@Composable
private fun skipLabel(ms: Long): String =
    if (ms <= 0) stringResource(R.string.common_off)
    else stringResource(R.string.show_more_skip_seconds, ms / 1000)
