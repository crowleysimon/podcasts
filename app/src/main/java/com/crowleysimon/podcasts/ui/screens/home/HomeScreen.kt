package com.crowleysimon.podcasts.ui.screens.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.foundation.focusable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.crowleysimon.family.ui.input.isInitialPress
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.podcasts.R
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.podcasts.ui.components.EpisodeRow
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.podcasts.ui.components.HintBar
import com.crowleysimon.family.ui.components.HomeTabs
import com.crowleysimon.podcasts.ui.format.Formatters
import com.crowleysimon.podcasts.ui.components.MiniPlayerHost
import com.crowleysimon.podcasts.ui.components.MiniPlayerViewModel
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.HardwareKey
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.Screen
import com.crowleysimon.podcasts.ui.theme.LocalPodcastsAccents
import com.crowleysimon.podcasts.work.displayText

private enum class HomeTab { InProgress, NewReleases }

@Composable
fun HomeScreen(
    navigator: Navigator,
    controller: AppController,
    viewModel: HomeViewModel = hiltViewModel(),
    miniPlayerViewModel: MiniPlayerViewModel = hiltViewModel(),
) {
    val content by viewModel.content.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val subtitleState by viewModel.subtitle.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val subtitle: String? = when (val s = subtitleState) {
        HomeViewModel.Subtitle.None -> null
        HomeViewModel.Subtitle.SkippedMetered ->
            stringResource(R.string.home_refresh_skipped_metered)
        is HomeViewModel.Subtitle.RefreshedJustNow ->
            stringResource(R.string.home_refresh_done, s.newEpisodes)
        HomeViewModel.Subtitle.Refreshing -> stringResource(R.string.home_refresh_running)
        is HomeViewModel.Subtitle.LastUpdated -> stringResource(
            R.string.home_updated_ago,
            Formatters.relativeTimeAgo(context, s.epochMillis, s.nowMillis),
        )
    }
    val refreshState by viewModel.refreshState.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val mini by miniPlayerViewModel.info.collectAsStateWithLifecycle()
    val now by viewModel.now.collectAsStateWithLifecycle()

    var activeTab by rememberSaveable { mutableStateOf(HomeTab.InProgress) }
    var userSwitchedTab by rememberSaveable { mutableStateOf(false) }
    var selectedInProgress by rememberSaveable { mutableIntStateOf(0) }
    var selectedNewReleases by rememberSaveable { mutableIntStateOf(0) }
    var bannerFocused by remember { mutableStateOf(false) }
    val listFocus = remember { FocusRequester() }
    val bannerFocus = remember { FocusRequester() }
    val inProgressListState = rememberLazyListState()
    val newReleasesListState = rememberLazyListState()

    val activeItems = when (activeTab) {
        HomeTab.InProgress -> content.inProgress
        HomeTab.NewReleases -> content.newReleases
    }
    val selectedIndex = when (activeTab) {
        HomeTab.InProgress -> selectedInProgress
        HomeTab.NewReleases -> selectedNewReleases
    }
    val select: (Int) -> Unit = { index ->
        when (activeTab) {
            HomeTab.InProgress -> selectedInProgress = index
            HomeTab.NewReleases -> selectedNewReleases = index
        }
    }

    LaunchedEffect(content.inProgress.size) {
        selectedInProgress = selectedInProgress.coerceIn(0, content.inProgress.lastIndex.coerceAtLeast(0))
    }
    LaunchedEffect(content.newReleases.size) {
        selectedNewReleases =
            selectedNewReleases.coerceIn(0, content.newReleases.lastIndex.coerceAtLeast(0))
    }
    LaunchedEffect(loaded, content.inProgress.isEmpty()) {
        if (loaded && !userSwitchedTab) {
            activeTab = if (content.inProgress.isEmpty()) HomeTab.NewReleases else HomeTab.InProgress
        }
    }

    val bothEmpty = content.inProgress.isEmpty() && content.newReleases.isEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown &&
                    (event.key == Key.DirectionLeft || event.key == Key.DirectionRight)
                ) {
                    userSwitchedTab = true
                    activeTab = when (activeTab) {
                        HomeTab.InProgress -> HomeTab.NewReleases
                        HomeTab.NewReleases -> HomeTab.InProgress
                    }
                    true
                } else {
                    false
                }
            },
    ) {
        ScreenHeader(title = stringResource(R.string.title_home), subtitle = subtitle)
        if (content.refreshFailed) {
            FocusableRow(
                focused = bannerFocused,
                modifier = Modifier
                    .focusRequester(bannerFocus)
                    .focusable()
                    .onFocusChanged { bannerFocused = it.isFocused }
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionDown -> {
                                listFocus.requestFocus()
                                true
                            }

                            Key.DirectionCenter, Key.Enter -> {
                                // Refreshing is an action, so a held OK must not refetch repeatedly.
                                if (!isInitialPress(event.nativeKeyEvent.repeatCount)) {
                                    return@onPreviewKeyEvent true
                                }
                                viewModel.refreshNow()
                                true
                            }

                            else -> false
                        }
                    },
                onClick = { viewModel.refreshNow() },
            ) {
                Text(
                    text = stringResource(R.string.home_refresh_failed),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        if (!(loaded && bothEmpty)) {
            HomeTabs(
                labels = listOf(
                    stringResource(R.string.home_tab_in_progress),
                    stringResource(R.string.home_tab_new_releases),
                ),
                selectedIndex = activeTab.ordinal,
                onSelect = { index ->
                    userSwitchedTab = true
                    activeTab = HomeTab.entries[index]
                },
            )
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .onKeyEvent { event ->
                    if (content.refreshFailed &&
                        event.type == KeyEventType.KeyDown &&
                        event.key == Key.DirectionUp &&
                        selectedIndex == 0
                    ) {
                        bannerFocus.requestFocus()
                        true
                    } else {
                        false
                    }
                },
        ) {
            // Each tab owns its scroll state. A tab switch swaps the whole content
            // list, so reusing one state made Compose treat rows that appear in both
            // tabs as reordered and tween them between positions.
            DpadList(
                items = activeItems,
                keyOf = { it.episode.id },
                selectedIndex = selectedIndex,
                onSelectedIndexChange = select,
                onConfirm = { navigator.push(Screen.Episode(it.episode.id)) },
                modifier = Modifier.fillMaxSize().testTag("home-list"),
                focusRequester = listFocus,
                wrapUp = !content.refreshFailed,
                listState = if (activeTab == HomeTab.InProgress) {
                    inProgressListState
                } else {
                    newReleasesListState
                },
            ) { item, focused ->
                // Keying each row by the active tab recreates its composition on a
                // switch, so the focus ring initialises at the new state instead of
                // animating off the row that was focused in the other tab.
                key(activeTab) {
                    EpisodeRow(
                        item = item,
                        focused = focused,
                        now = now,
                        isCurrent = item.episode.id == playerState.currentEpisodeId,
                        isPlaying = playerState.isPlaying,
                        onClick = { navigator.push(Screen.Episode(item.episode.id)) },
                    )
                }
            }
            if (loaded && bothEmpty) {
                EmptyState(
                    title = stringResource(R.string.empty_no_podcasts),
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (loaded && activeItems.isEmpty()) {
                EmptyState(
                    title = emptyMessage(activeTab),
                    subtitle = emptyHint(activeTab),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        MiniPlayerHost(info = mini, viewModel = miniPlayerViewModel)
        val done = refreshState as? RefreshUiState.Done
        if (done != null) {
            Text(
                text = done.summary.displayText(),
                style = MaterialTheme.typography.bodySmall,
                color = if (done.summary.failedPodcasts > 0 && !done.summary.skippedMetered) {
                    MaterialTheme.colorScheme.error
                } else {
                    LocalPodcastsAccents.current.success
                },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
        val primaryHint = when {
            activeItems.isNotEmpty() -> Hint(
                "OK",
                stringResource(R.string.hint_open),
                {
                    activeItems.getOrNull(selectedIndex)?.let { item ->
                        navigator.push(Screen.Episode(item.episode.id))
                    }
                },
            )

            // The active tab has no rows, so OK would do nothing. Offer the real
            // tab switch instead; the empty state already names the same gesture.
            loaded && !bothEmpty -> {
                val nextTab = when (activeTab) {
                    HomeTab.InProgress -> HomeTab.NewReleases
                    HomeTab.NewReleases -> HomeTab.InProgress
                }
                Hint(
                    key = if (nextTab == HomeTab.NewReleases) "►" else "◄",
                    label = stringResource(
                        if (nextTab == HomeTab.NewReleases) {
                            R.string.home_tab_new_releases
                        } else {
                            R.string.home_tab_in_progress
                        },
                    ),
                    onClick = {
                        userSwitchedTab = true
                        activeTab = nextTab
                    },
                )
            }

            else -> null
        }
        HintBar(
            hints = listOfNotNull(primaryHint) +
                listOf(
                    Hint("Call", stringResource(R.string.hint_play_pause), { viewModel.togglePlayPause() }),
                    Hint("#", stringResource(R.string.hint_player), { controller.handleKey(HardwareKey.Pound) }),
                    Hint("*", stringResource(R.string.hint_more), { navigator.push(Screen.More) }),
                ),
        )
    }
}

@Composable
private fun emptyMessage(tab: HomeTab): String = when (tab) {
    HomeTab.InProgress -> stringResource(R.string.home_empty_in_progress)
    HomeTab.NewReleases -> stringResource(R.string.home_empty_new_releases)
}

@Composable
private fun emptyHint(tab: HomeTab): String = when (tab) {
    HomeTab.InProgress -> stringResource(R.string.home_hint_new_releases)
    HomeTab.NewReleases -> stringResource(R.string.home_hint_in_progress)
}
