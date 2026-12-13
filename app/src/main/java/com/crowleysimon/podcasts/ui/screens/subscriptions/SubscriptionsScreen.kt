package com.crowleysimon.podcasts.ui.screens.subscriptions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.focus.FocusRequester
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.podcasts.ui.components.HintBar
import com.crowleysimon.podcasts.ui.components.PodcastRow
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.HardwareKey
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.Screen
import com.crowleysimon.podcasts.R

@Composable
fun SubscriptionsScreen(
    navigator: Navigator,
    controller: AppController,
    viewModel: SubscriptionsViewModel = hiltViewModel(),
) {
    val shows by viewModel.shows.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val listFocus = remember { FocusRequester() }
    val overrideOwner = remember { Any() }

    LaunchedEffect(shows.size) {
        selected = selected.coerceIn(0, shows.lastIndex.coerceAtLeast(0))
    }

    SideEffect {
        controller.setKeyOverride(overrideOwner) { key ->
            if (key == HardwareKey.Star) {
                val show = shows.getOrNull(selected)
                if (show != null) {
                    navigator.push(Screen.ShowMore(show.podcast.id))
                } else {
                    navigator.push(Screen.More)
                }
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
        ScreenHeader(title = stringResource(R.string.title_subscriptions), subtitle = null)
        if (loaded && shows.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.empty_no_podcasts),
                modifier = Modifier.weight(1f),
            )
        } else {
            DpadList(
                items = shows,
                keyOf = { it.podcast.id },
                selectedIndex = selected,
                onSelectedIndexChange = { selected = it },
                onConfirm = { navigator.push(Screen.Show(it.podcast.id)) },
                modifier = Modifier.weight(1f),
                focusRequester = listFocus,
            ) { item, focused ->
                PodcastRow(
                    item = item,
                    focused = focused,
                    onClick = { navigator.push(Screen.Show(item.podcast.id)) },
                )
            }
        }
        HintBar(
            hints = listOf(
                Hint("#", stringResource(R.string.hint_player), { controller.handleKey(HardwareKey.Pound) }),
                Hint("*", stringResource(R.string.hint_more), { controller.handleKey(HardwareKey.Star) }),
            ),
        )
    }
}
