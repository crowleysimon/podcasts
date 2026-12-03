package com.crowleysimon.podcasts.ui.screens.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.crowleysimon.family.ui.input.isInitialPress
import com.crowleysimon.family.ui.input.literalDigit
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.podcasts.ui.components.ArtworkThumb
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.podcasts.ui.components.EpisodeRow
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.podcasts.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.components.SectionHeader
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.PreviewArgs
import com.crowleysimon.podcasts.ui.nav.Screen
import com.crowleysimon.podcasts.R
import androidx.compose.ui.res.pluralStringResource

@Composable
fun SearchScreen(
    controller: AppController,
    navigator: Navigator,
    onClose: () -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val now by viewModel.now.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val submitted by viewModel.submitted.collectAsStateWithLifecycle()
    val items by viewModel.items.collectAsStateWithLifecycle()
    val searching by viewModel.searching.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    var fieldFocused by remember { mutableStateOf(false) }
    val fieldFocus = remember { FocusRequester() }
    val resultsFocus = remember { FocusRequester() }

    // A no-results verdict belongs only to the term that actually ran. While a
    // draft is unsubmitted, leave the body clear and let the hint explain Down.
    val draftSubmitted = submitted.isNotBlank() && query.trim() == submitted
    val rows = if (items.isEmpty() && draftSubmitted) listOf(SearchItem.Empty) else items
    val focusFirstResult = {
        selected = rows.indexOfFirst { it !is SearchItem.Header }.coerceAtLeast(0)
        resultsFocus.requestFocus()
    }
    val submitSearch: () -> Unit = {
        viewModel.runSearch()
        focusFirstResult()
    }

    LaunchedEffect(Unit) { fieldFocus.requestFocus() }
    LaunchedEffect(rows.size) {
        selected = selected.coerceIn(0, rows.lastIndex.coerceAtLeast(0))
    }
    DisposableEffect(Unit) {
        onDispose { controller.hardwareShortcutsEnabled = true }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.title_search))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Text(stringResource(R.string.search_field_prefix), style = MaterialTheme.typography.bodyLarge)
            BasicTextField(
                value = query,
                onValueChange = viewModel::setQuery,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submitSearch() }),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(fieldFocus)
                    .onFocusChanged { focusState ->
                        controller.hardwareShortcutsEnabled = !focusState.isFocused
                        fieldFocused = focusState.isFocused
                    }
                    .onPreviewKeyEvent { event ->
                        val digit = event.key.literalDigit()
                        if (event.type == KeyEventType.KeyDown && digit != null) {
                            // The T9 IME remaps keypad digits to letters before
                            // the field sees them ("podnews 2026" arrived as
                            // "podnews a am"), so the field types the digit
                            // itself and consumes the key. Read the live draft:
                            // the composed query can lag a fast key sequence.
                            // A held digit consumes without appending.
                            if (isInitialPress(event.nativeKeyEvent.repeatCount)) {
                                viewModel.setQuery(viewModel.query.value + digit)
                            }
                            true
                        } else if (event.type == KeyEventType.KeyDown &&
                            isInitialPress(event.nativeKeyEvent.repeatCount) &&
                            (event.key == Key.DirectionCenter || event.key == Key.Enter)
                        ) {
                            // Running a search is an action, so a held OK must not re-run it.
                            // The IME's Search action above is the primary OK path;
                            // this handles an OK the IME lets through as a raw key.
                            submitSearch()
                            true
                        } else if (event.type == KeyEventType.KeyDown &&
                            event.key == Key.DirectionDown
                        ) {
                            // Down is the raw-key fallback when the IME swallows
                            // OK. Compare the live draft and read it in runSearch,
                            // then hand focus to the first result.
                            if (viewModel.query.value.trim() != viewModel.submitted.value) {
                                viewModel.runSearch()
                            }
                            focusFirstResult()
                            true
                        } else {
                            false
                        }
                    },
            )
        }
        DpadList(
            items = rows,
            keyOf = { item ->
                when (item) {
                    is SearchItem.Header -> "header:${item.title}"
                    is SearchItem.EpisodeResult -> "episode:${item.item.episode.id}"
                    is SearchItem.ShowResult -> "show:${item.item.id}"
                    is SearchItem.ItunesResult -> "itunes:${item.result.feedUrl}"
                    SearchItem.Retry -> "retry"
                    SearchItem.Empty -> "empty"
                }
            },
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            onConfirm = { item ->
                when (item) {
                    is SearchItem.EpisodeResult -> navigator.push(Screen.Episode(item.item.episode.id))
                    is SearchItem.ShowResult -> navigator.push(Screen.Show(item.item.id))
                    is SearchItem.ItunesResult -> {
                        val existing = item.subscribedPodcastId
                        if (existing != null) {
                            navigator.push(Screen.Show(existing))
                        } else {
                            navigator.push(
                                Screen.Preview(
                                    PreviewArgs(
                                        feedUrl = item.result.feedUrl,
                                        title = item.result.title,
                                        author = item.result.author,
                                        artworkUrl = item.result.artworkUrl,
                                        genre = item.result.genre,
                                        trackCount = item.result.trackCount,
                                    ),
                                ),
                            )
                        }
                    }

                    SearchItem.Retry, SearchItem.Empty -> viewModel.runSearch()
                    is SearchItem.Header -> Unit
                }
            },
            modifier = Modifier.weight(1f),
            focusRequester = resultsFocus,
            autoFocus = false,
            isSelectable = { it !is SearchItem.Header },
        ) { item, focused ->
            when (item) {
                is SearchItem.Header -> SectionHeader(title = item.title)

                is SearchItem.EpisodeResult -> EpisodeRow(
                    item = item.item,
                    focused = focused,
                    now = now,
                    onClick = { navigator.push(Screen.Episode(item.item.episode.id)) },
                )

                is SearchItem.ShowResult -> FocusableRow(
                    focused = focused,
                    onClick = { navigator.push(Screen.Show(item.item.id)) },
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        ArtworkThumb(url = item.item.imageUrl, size = 48.dp)
                        Column(modifier = Modifier.padding(start = 10.dp)) {
                            Text(
                                text = item.item.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                            item.item.author?.let { author ->
                                Text(
                                    text = author,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }

                is SearchItem.ItunesResult -> FocusableRow(
                    focused = focused,
                    onClick = {
                        val existing = item.subscribedPodcastId
                        if (existing != null) {
                            navigator.push(Screen.Show(existing))
                        } else {
                            navigator.push(
                                Screen.Preview(
                                    PreviewArgs(
                                        feedUrl = item.result.feedUrl,
                                        title = item.result.title,
                                        author = item.result.author,
                                        artworkUrl = item.result.artworkUrl,
                                        genre = item.result.genre,
                                        trackCount = item.result.trackCount,
                                    ),
                                ),
                            )
                        }
                    },
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        ArtworkThumb(url = item.result.artworkUrl, size = 48.dp)
                        Column(modifier = Modifier.padding(start = 10.dp)) {
                            Text(
                                text = item.result.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                            )
                            val subtitle = listOfNotNull(
                                item.result.author,
                                item.result.genre,
                                item.result.trackCount?.let {
            pluralStringResource(R.plurals.search_result_episode_count, it, it)
        },
                            ).joinToString(" · ")
                            Text(
                                text = if (item.subscribedPodcastId != null) {
                                    stringResource(R.string.search_subscribed)
                                } else {
                                    subtitle
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (item.subscribedPodcastId != null) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                            )
                        }
                    }
                }

                SearchItem.Retry -> FocusableRow(
                    focused = focused,
                    onClick = { viewModel.runSearch() },
                ) {
                    Text(
                        text = stringResource(R.string.search_unavailable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                SearchItem.Empty -> EmptyState(
                    title = if (searching) {
                        stringResource(R.string.search_searching)
                    } else {
                        stringResource(R.string.search_no_results, submitted)
                    },
                    modifier = Modifier.clickable { viewModel.runSearch() },
                )
            }
        }
        HintBar(
            hints = if (fieldFocused) {
                // Back belongs to the IME and OK now runs the Search action;
                // Down stays the raw-key fallback promised here.
                listOf(
                    Hint(
                        "Down",
                        stringResource(
                            if (draftSubmitted) R.string.hint_results else R.string.hint_search_down,
                        ),
                    ) {
                        if (viewModel.query.value.trim() != viewModel.submitted.value) {
                            viewModel.runSearch()
                        }
                        focusFirstResult()
                    },
                )
            } else {
                emptyList()
            },
        )
    }
}
