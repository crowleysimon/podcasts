package com.crowleysimon.podcasts.ui.screens.show

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.podcasts.data.EpisodeFilter
import com.crowleysimon.podcasts.data.EpisodeListItem
import com.crowleysimon.podcasts.ui.components.ArtworkThumb
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.podcasts.ui.components.EpisodeRow
import com.crowleysimon.family.ui.components.FilterBar
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.podcasts.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.HardwareKey
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.Screen
import com.crowleysimon.podcasts.ui.screens.home.RefreshUiState
import com.crowleysimon.podcasts.work.displayText
import com.crowleysimon.podcasts.R

internal sealed interface ShowRow {
    data object Banner : ShowRow
    data class Episode(val item: EpisodeListItem) : ShowRow
}

internal fun showRows(errorMessage: String?, episodes: List<EpisodeListItem>): List<ShowRow> =
    buildList {
        if (errorMessage != null) add(ShowRow.Banner)
        addAll(episodes.map { ShowRow.Episode(it) })
    }

@Composable
fun ShowScreen(
    podcastId: String,
    navigator: Navigator,
    controller: AppController,
    viewModel: ShowViewModel = hiltViewModel(),
) {
    val now by viewModel.now.collectAsStateWithLifecycle()
    val podcast by viewModel.podcast.collectAsStateWithLifecycle()
    val items by viewModel.episodeItems.collectAsStateWithLifecycle()
    val totalEpisodeCount by viewModel.totalEpisodeCount.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val refreshState by viewModel.refreshState.collectAsStateWithLifecycle()

    val errorMessage = podcast?.errorMessage
    val rows = showRows(errorMessage, items)

    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }
    var filterFocused by remember { mutableStateOf(false) }
    val filterFocus = remember { FocusRequester() }
    val listFocus = remember { FocusRequester() }

    LaunchedEffect(podcastId) { viewModel.observe(podcastId) }
    LaunchedEffect(Unit) { listFocus.requestFocus() }
    LaunchedEffect(rows.size) {
        selectedIndex = selectedIndex.coerceIn(0, rows.lastIndex.coerceAtLeast(0))
    }

    val filterLabel = when (filter) {
        EpisodeFilter.ALL -> stringResource(R.string.show_filter_all)
        EpisodeFilter.UNPLAYED -> stringResource(R.string.show_filter_unplayed)
        EpisodeFilter.DOWNLOADED -> stringResource(R.string.show_filter_downloaded)
    }

    val enterList: () -> Unit = {
        filterFocused = false
        listFocus.requestFocus()
    }

    val hints = if (filterFocused) {
        listOf(
            Hint("◀▶", stringResource(R.string.hint_adjust), { viewModel.cycleFilter() }),
            Hint("Down", stringResource(R.string.hint_list), enterList),
        )
    } else {
        listOf(
            Hint("Call", stringResource(R.string.hint_play_pause), { viewModel.togglePlayPause() }),
            Hint("#", stringResource(R.string.hint_player), { controller.handleKey(HardwareKey.Pound) }),
            Hint("*", stringResource(R.string.hint_more), { controller.handleKey(HardwareKey.Star) }),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (!filterFocused || event.type != KeyEventType.KeyDown) {
                    false
                } else {
                    when (event.key) {
                        Key.DirectionLeft -> {
                            viewModel.cycleFilter(FilterDirection.PREVIOUS)
                            true
                        }

                        Key.DirectionRight -> {
                            viewModel.cycleFilter(FilterDirection.NEXT)
                            true
                        }

                        else -> false
                    }
                }
            },
    ) {
        ScreenHeader(title = podcast?.title ?: stringResource(R.string.show_untitled))
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkThumb(url = podcast?.imageUrl, size = 64.dp)
            Column(modifier = Modifier.padding(start = 12.dp)) {
                podcast?.author?.let { author ->
                    Text(
                        text = author,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = pluralStringResource(
                        R.plurals.show_episode_count,
                        totalEpisodeCount,
                        totalEpisodeCount,
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        FilterBar(
            label = stringResource(R.string.show_filter_label, filterLabel),
            focused = filterFocused,
            onCycle = { viewModel.cycleFilter() },
            onEnterList = enterList,
            onFocused = { filterFocused = true },
            focusRequester = filterFocus,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .onKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown &&
                        event.key == Key.DirectionUp &&
                        selectedIndex == 0 &&
                        !filterFocused
                    ) {
                        filterFocused = true
                        filterFocus.requestFocus()
                        true
                    } else {
                        false
                    }
                },
        ) {
            DpadList(
                items = rows,
                keyOf = { row ->
                    when (row) {
                        ShowRow.Banner -> "banner"
                        is ShowRow.Episode -> row.item.episode.id
                    }
                },
                selectedIndex = selectedIndex,
                onSelectedIndexChange = { selectedIndex = it },
                onConfirm = { row ->
                    when (row) {
                        ShowRow.Banner -> viewModel.refreshNow()
                        is ShowRow.Episode -> navigator.push(Screen.Episode(row.item.episode.id))
                    }
                },
                modifier = Modifier.fillMaxSize(),
                focusRequester = listFocus,
                wrapUp = false,
                autoFocus = false,
            ) { row, focused ->
                when (row) {
                    ShowRow.Banner -> FocusableRow(
                        focused = focused,
                        onClick = { viewModel.refreshNow() },
                    ) {
                        Text(
                            text = errorMessage ?: stringResource(R.string.show_refresh_failed),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    is ShowRow.Episode -> EpisodeRow(
                        item = row.item,
                        focused = focused,
                        now = now,
                        showArtwork = false,
                        showPodcastTitle = false,
                        onClick = { navigator.push(Screen.Episode(row.item.episode.id)) },
                    )
                }
            }
            if (podcast != null && rows.isEmpty()) {
                EmptyState(
                    title = when {
                        totalEpisodeCount == 0 -> stringResource(R.string.show_empty)
                        filter == EpisodeFilter.UNPLAYED ->
                            stringResource(R.string.show_empty_unplayed)
                        filter == EpisodeFilter.DOWNLOADED ->
                            stringResource(R.string.show_empty_downloaded)
                        else -> stringResource(R.string.show_empty)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        val done = refreshState as? RefreshUiState.Done
        if (done != null) {
            Text(
                text = done.summary.displayText(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
        HintBar(hints = hints)
    }
}
