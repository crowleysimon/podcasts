package com.crowleysimon.podcasts.ui.screens.nowplaying

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.playback.PLAYBACK_SPEED_PRESETS
import com.crowleysimon.podcasts.playback.PlayerState
import com.crowleysimon.podcasts.ui.components.ArtworkThumb
import com.crowleysimon.family.ui.components.ConfirmDialog
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.podcasts.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.icons.FamilyIcons
import com.crowleysimon.podcasts.ui.format.Formatters
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.HardwareKey
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.Screen
import com.crowleysimon.podcasts.R

private sealed interface NowPlayingItem {
    data object Transport : NowPlayingItem
    data class Setting(val id: String, val label: String, val value: String) : NowPlayingItem
    data class Navigation(val id: String, val label: String) : NowPlayingItem
}

@Composable
fun NowPlayingScreen(
    navigator: Navigator,
    controller: AppController,
    viewModel: NowPlayingViewModel = hiltViewModel(),
) {
    val episode by viewModel.episode.collectAsStateWithLifecycle()
    val podcast by viewModel.podcast.collectAsStateWithLifecycle()
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val queueSize by viewModel.queueSize.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val defaultSpeed by viewModel.defaultSpeed.collectAsStateWithLifecycle()
    val skipBackSeconds by viewModel.skipBackSeconds.collectAsStateWithLifecycle()
    val skipForwardSeconds by viewModel.skipForwardSeconds.collectAsStateWithLifecycle()

    var selectedIndex by remember { mutableIntStateOf(0) }
    var confirmDeleteDownload by remember { mutableStateOf(false) }
    val overrideOwner = remember { Any() }

    SideEffect {
        controller.setKeyOverride(overrideOwner) { key ->
            if (key == HardwareKey.Star) {
                val id = playerState.currentEpisodeId
                if (id != null) {
                    navigator.push(Screen.NowPlayingMore)
                    true
                } else {
                    false
                }
            } else {
                false
            }
        }
    }
    DisposableEffect(overrideOwner) {
        onDispose { controller.clearKeyOverride(overrideOwner) }
    }

    val current = episode
    if (current == null) {
        NowPlayingEmptyState(onBack = { navigator.pop() })
        return
    }
    val sleepValue = when {
        playerState.sleepTimerPreset.chapterCount > 0 -> playerState.sleepTimerPreset.label
        playerState.sleepTimerEndOfEpisode -> stringResource(R.string.np_sleep_end_of_episode)
        playerState.sleepTimerRemainingMs != null -> Formatters.countdown(playerState.sleepTimerRemainingMs!!)
        else -> stringResource(R.string.common_off)
    }
    val items = buildList {
        add(NowPlayingItem.Transport)
        add(NowPlayingItem.Setting("speed", stringResource(R.string.np_speed), "${playerState.speed}×"))
        add(NowPlayingItem.Setting("sleep", stringResource(R.string.np_sleep), sleepValue))
        if (chapters.isNotEmpty()) {
            add(NowPlayingItem.Navigation("chapters", stringResource(R.string.np_chapters, chapters.size)))
        }
        add(NowPlayingItem.Navigation("queue", stringResource(R.string.np_up_next, queueSize)))
        add(NowPlayingItem.Navigation("notes", stringResource(R.string.np_episode_details)))
        add(
            NowPlayingItem.Setting(
                "download",
                downloadLabel(current.downloadState, current.downloadError),
                "",
            ),
        )
    }

    val activate: (NowPlayingItem) -> Unit = { item ->
        when (item) {
            NowPlayingItem.Transport -> viewModel.togglePlayPause()
            is NowPlayingItem.Setting -> when (item.id) {
                "speed" -> navigator.push(Screen.SpeedPicker)
                "sleep" -> navigator.push(Screen.SleepPicker)
                "download" -> when (current.downloadState) {
                    DownloadState.DOWNLOADED.name -> confirmDeleteDownload = true
                    DownloadState.DOWNLOADING.name, DownloadState.QUEUED.name -> {
                        navigator.push(Screen.Downloads)
                    }

                    else -> viewModel.download(current.id)
                }
            }

            is NowPlayingItem.Navigation -> when (item.id) {
                "chapters" -> navigator.push(Screen.Chapters(current.id))
                "queue" -> navigator.push(Screen.Queue)
                "notes" -> navigator.push(Screen.Episode(current.id))
            }
        }
    }
    val focusedItem = items.getOrNull(selectedIndex)

    LaunchedEffect(items.size) {
        selectedIndex = selectedIndex.coerceIn(0, items.lastIndex.coerceAtLeast(0))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> handleHorizontal(
                        items = items,
                        selectedIndex = selectedIndex,
                        direction = -1,
                        playerState = playerState,
                        hasChapters = chapters.isNotEmpty(),
                        skipBackMs = skipBackSeconds * 1000L,
                        skipForwardMs = skipForwardSeconds * 1000L,
                        viewModel = viewModel,
                    )

                    Key.DirectionRight -> handleHorizontal(
                        items = items,
                        selectedIndex = selectedIndex,
                        direction = 1,
                        playerState = playerState,
                        hasChapters = chapters.isNotEmpty(),
                        skipBackMs = skipBackSeconds * 1000L,
                        skipForwardMs = skipForwardSeconds * 1000L,
                        viewModel = viewModel,
                    )
                    else -> false
                }
            },
    ) {
        ScreenHeader(title = stringResource(R.string.title_now_playing))
        BoxWithConstraints {
            // Below ~240dp the 16dp row padding and the 96dp artwork left the
            // two-line title only ~60dp, so it ellipsised to noise. Narrow
            // headers drop the artwork to 64dp and the weighted title column
            // takes the remaining width; at and above 240dp the geometry is
            // unchanged.
            val narrow = maxWidth < 240.dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkThumb(
                    url = current.imageUrl ?: podcast?.imageUrl,
                    size = if (narrow) 64.dp else 96.dp,
                    modifier = Modifier.testTag("now-playing-artwork"),
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 12.dp),
                ) {
                    Text(
                        text = current.title,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = podcast?.title.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        val duration = playerState.durationMs.coerceAtLeast(current.durationSeconds?.times(1000) ?: 0)
        val progress = if (duration > 0) {
            (playerState.positionMs.toFloat() / duration).coerceIn(0f, 1f)
        } else {
            0f
        }
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            LinearWavyProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.outlineVariant,
                amplitude = { if (playerState.isPlaying) 1f else 0f },
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = Formatters.duration(playerState.positionMs / 1000),
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (duration > 0) {
                        "-" + Formatters.duration((duration - playerState.positionMs) / 1000)
                    } else {
                        ""
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        DpadList(
            items = items,
            keyOf = { item ->
                when (item) {
                    NowPlayingItem.Transport -> "transport"
                    is NowPlayingItem.Setting -> "setting:${item.id}"
                    is NowPlayingItem.Navigation -> "nav:${item.id}"
                }
            },
            selectedIndex = selectedIndex,
            onSelectedIndexChange = { selectedIndex = it },
            onConfirm = activate,
            modifier = Modifier.weight(1f),
        ) { item, focused ->
            when (item) {
                NowPlayingItem.Transport -> FocusableRow(
                    focused = focused,
                    onClick = { activate(item) },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .testTag("transport-back")
                                .focusProperties { canFocus = false }
                                .clickable { viewModel.seekBy(-skipBackSeconds * 1000L) }
                                .padding(4.dp),
                        ) {
                            Icon(
                                imageVector = FamilyIcons.ChevronLeft,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.np_seek_back, skipBackSeconds),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Icon(
                            imageVector = if (playerState.isPlaying) FamilyIcons.Pause else FamilyIcons.Play,
                            contentDescription = stringResource(
                                if (playerState.isPlaying) R.string.cd_pause else R.string.cd_play,
                            ),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .testTag("transport-toggle")
                                .focusProperties { canFocus = false }
                                .clickable { viewModel.togglePlayPause() }
                                .padding(4.dp)
                                .size(28.dp),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .testTag("transport-forward")
                                .focusProperties { canFocus = false }
                                .clickable { viewModel.seekBy(skipForwardSeconds * 1000L) }
                                .padding(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.np_seek_forward, skipForwardSeconds),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Icon(
                                imageVector = FamilyIcons.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                is NowPlayingItem.Setting -> FocusableRow(
                    focused = focused,
                    onClick = { activate(item) },
                ) {
                    Text(
                        text = if (item.value.isBlank()) item.label else stringResource(R.string.np_setting_value, item.label, item.value),
                        style = MaterialTheme.typography.bodyLarge,
                        color = when (item.id) {
                            "download" -> when (current.downloadState) {
                                DownloadState.DOWNLOADED.name,
                                DownloadState.FAILED.name -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurface
                            }

                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    )
                }

                is NowPlayingItem.Navigation -> FocusableRow(
                    focused = focused,
                    onClick = { activate(item) },
                ) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        val horizontalHint = when (focusedItem) {
            NowPlayingItem.Transport -> Hint(
                "◀▶",
                stringResource(R.string.hint_seek),
                { viewModel.seekBy(skipForwardSeconds * 1000L) },
            )

            is NowPlayingItem.Setting -> if (focusedItem.id == "speed" || focusedItem.id == "sleep") {
                Hint(
                    "◀▶",
                    stringResource(R.string.hint_adjust),
                    {
                        handleHorizontal(
                            items = items,
                            selectedIndex = selectedIndex,
                            direction = 1,
                            playerState = playerState,
                            hasChapters = chapters.isNotEmpty(),
                            skipBackMs = skipBackSeconds * 1000L,
                            skipForwardMs = skipForwardSeconds * 1000L,
                            viewModel = viewModel,
                        )
                    },
                )
            } else {
                null
            }

            else -> null
        }
        HintBar(
            hints = listOfNotNull(horizontalHint) +
                listOf(
                    Hint("Call", stringResource(R.string.hint_play_pause), { viewModel.togglePlayPause() }),
                    Hint("#", stringResource(R.string.hint_close), { controller.handleKey(HardwareKey.Pound) }),
                    Hint("*", stringResource(R.string.hint_more), { controller.handleKey(HardwareKey.Star) }),
                ),
        )
    }

    if (confirmDeleteDownload) {
        ConfirmDialog(
            title = stringResource(R.string.episode_download_delete),
            message = stringResource(R.string.episode_download_delete_message),
            confirmLabel = stringResource(R.string.episode_download_delete_confirm),
            cancelLabel = stringResource(R.string.common_cancel),
            onConfirm = {
                confirmDeleteDownload = false
                viewModel.deleteDownload(current.id)
            },
            onDismiss = { confirmDeleteDownload = false },
        )
    }
}

@Composable
internal fun NowPlayingEmptyState(onBack: () -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.title_now_playing))
        EmptyState(
            title = stringResource(R.string.np_nothing_playing),
            modifier = Modifier.weight(1f),
        )
        HintBar(hints = emptyList())
    }
}

private fun handleHorizontal(
    items: List<NowPlayingItem>,
    selectedIndex: Int,
    direction: Int,
    playerState: PlayerState,
    hasChapters: Boolean,
    skipBackMs: Long,
    skipForwardMs: Long,
    viewModel: NowPlayingViewModel,
): Boolean = when (val item = items.getOrNull(selectedIndex)) {
    NowPlayingItem.Transport -> {
        viewModel.seekBy(if (direction < 0) -skipBackMs else skipForwardMs)
        true
    }

    is NowPlayingItem.Setting -> when (item.id) {
        "speed" -> {
            viewModel.setSpeed(nextSpeedFromLabel(item.value, direction))
            true
        }

        "sleep" -> {
            viewModel.setSleepTimer(nextSleepPreset(playerState.sleepTimerPreset, hasChapters, direction))
            true
        }

        else -> false
    }

    else -> false
}

private fun nextSpeed(current: Float, defaultSpeed: Float, direction: Int): Float {
    val values = PLAYBACK_SPEED_PRESETS
    val index = values.indexOfFirst { kotlin.math.abs(it - current) < 0.01f }
    val next = (index + direction).coerceIn(0, values.lastIndex)
    return values[if (next < 0) 0 else next]
}

private fun nextSpeedFromLabel(label: String, direction: Int): Float {
    val current = label.removeSuffix("×").toFloatOrNull() ?: 1.0f
    return nextSpeed(current, 1.0f, direction)
}

@Composable
private fun downloadLabel(state: String, error: String?): String = when (state) {
    DownloadState.QUEUED.name -> stringResource(R.string.np_download_queued)
    DownloadState.DOWNLOADING.name -> stringResource(R.string.np_download_progress)
    DownloadState.DOWNLOADED.name -> stringResource(R.string.np_download_delete)
    DownloadState.FAILED.name -> stringResource(
        R.string.np_download_retry,
        error ?: stringResource(R.string.episode_download_failed),
    )

    else -> stringResource(R.string.np_download_download)
}
