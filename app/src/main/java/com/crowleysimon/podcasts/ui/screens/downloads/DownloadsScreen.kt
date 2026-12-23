package com.crowleysimon.podcasts.ui.screens.downloads

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.podcasts.data.EpisodeListItem
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.podcasts.ui.components.EpisodeArtwork
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.podcasts.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.components.SectionHeader
import com.crowleysimon.podcasts.ui.format.Formatters
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.HardwareKey
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.Screen
import com.crowleysimon.podcasts.R

internal fun downloadItemKey(item: DownloadItem): String = when (item) {
    DownloadItem.Storage -> "storage"
    is DownloadItem.Header -> "header:${item.title}"
    is DownloadItem.Failed -> "failed:${item.item.episode.id}"
    is DownloadItem.Queued -> "queued:${item.item.episode.id}"
    is DownloadItem.Downloading -> "downloading:${item.item.episode.id}"
    is DownloadItem.Downloaded -> "downloaded:${item.item.episode.id}"
    DownloadItem.RetryAll -> "retry-all"
}

@Composable
fun DownloadsScreen(
    navigator: Navigator,
    controller: AppController,
    viewModel: DownloadsViewModel = hiltViewModel(),
) {
    val now by viewModel.now.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val storageSummary by viewModel.storageSummary.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val listFocus = remember { FocusRequester() }
    val rows = listOf(DownloadItem.Storage) + items
    val overrideOwner = remember { Any() }

    LaunchedEffect(items.size) {
        selected = selected.coerceIn(0, rows.lastIndex.coerceAtLeast(0))
    }

    // Star is the focused row's context action; non-downloaded rows keep the
    // screen-wide options (which AppController opens when the override declines).
    SideEffect {
        controller.setKeyOverride(overrideOwner) { key ->
            val item = rows.getOrNull(selected)
            if (key == HardwareKey.Star && item is DownloadItem.Downloaded) {
                navigator.push(Screen.DownloadsMore(item.item.episode.id))
                true
            } else {
                false
            }
        }
    }
    DisposableEffect(overrideOwner) {
        onDispose { controller.clearKeyOverride(overrideOwner) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.title_downloads))
        if (items.isEmpty()) {
            Text(
                text = storageSummary,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            )
            EmptyState(
                title = stringResource(R.string.downloads_empty),
                modifier = Modifier.weight(1f),
            )
        } else {
            DpadList(
                items = rows,
                keyOf = ::downloadItemKey,
                selectedIndex = selected,
                onSelectedIndexChange = { selected = it },
                onConfirm = { item ->
                    when (item) {
                        DownloadItem.Storage -> Unit
                        is DownloadItem.Failed -> viewModel.retry(item.item.episode.id)
                        is DownloadItem.Queued -> viewModel.cancel(item.item.episode.id)
                        is DownloadItem.Downloading -> viewModel.cancel(item.item.episode.id)
                        is DownloadItem.Downloaded -> navigator.push(Screen.Episode(item.item.episode.id))
                        DownloadItem.RetryAll -> viewModel.retryAll()
                        is DownloadItem.Header -> Unit
                    }
                },
                modifier = Modifier.weight(1f),
                focusRequester = listFocus,
                isSelectable = { it !is DownloadItem.Header && it !is DownloadItem.Storage },
            ) { item, focused ->
                when (item) {
                    DownloadItem.Storage -> Text(
                        text = storageSummary,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    )

                    is DownloadItem.Header -> SectionHeader(title = item.title)

                    is DownloadItem.Failed -> DownloadRow(
                        item = item.item,
                        focused = focused,
                        onClick = { viewModel.retry(item.item.episode.id) },
                    ) {
                        Text(
                            text = item.item.episode.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = item.item.episode.downloadError ?: stringResource(R.string.downloads_failed),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    is DownloadItem.Queued -> DownloadRow(
                        item = item.item,
                        focused = focused,
                        onClick = { viewModel.cancel(item.item.episode.id) },
                    ) {
                        Text(
                            text = item.item.episode.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(R.string.downloads_queued_cancel),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    is DownloadItem.Downloading -> DownloadRow(
                        item = item.item,
                        focused = focused,
                        onClick = { viewModel.cancel(item.item.episode.id) },
                    ) {
                        Text(
                            text = item.item.episode.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val total = item.item.episode.downloadTotalBytes ?: 0
                        if (total > 0) {
                            LinearProgressIndicator(
                                progress = {
                                    (item.item.episode.downloadedBytes.toFloat() / total).coerceIn(0f, 1f)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                color = MaterialTheme.colorScheme.secondary,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            )
                        } else {
                            Text(
                                text = stringResource(R.string.downloads_downloading_cancel),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    is DownloadItem.Downloaded -> DownloadRow(
                        item = item.item,
                        focused = focused,
                        onClick = { navigator.push(Screen.Episode(item.item.episode.id)) },
                    ) {
                        Text(
                            text = item.item.episode.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${Formatters.bytes(item.item.episode.downloadedBytes)}" +
                                stringResource(R.string.dot_separator) + Formatters.relativeTime(
                                context = LocalContext.current,
                                epochMillis = item.item.episode.updatedAt,
                                now = now,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    DownloadItem.RetryAll -> FocusableRow(
                        focused = focused,
                        onClick = { viewModel.retryAll() },
                    ) {
                        Text(
                            text = stringResource(R.string.downloads_retry_all),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
        status?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
        HintBar(
            hints = listOf(
                Hint("#", stringResource(R.string.hint_player), { controller.handleKey(HardwareKey.Pound) }),
                Hint("*", stringResource(R.string.hint_more), { controller.handleKey(HardwareKey.Star) }),
            ),
        )
    }
}

@Composable
private fun DownloadRow(
    item: EpisodeListItem,
    focused: Boolean,
    onClick: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    FocusableRow(focused = focused, onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EpisodeArtwork(
                item = item,
                modifier = Modifier
                    .padding(end = 12.dp)
                    .testTag("download-artwork"),
            )
            Column(modifier = Modifier.weight(1f), content = content)
        }
    }
}
