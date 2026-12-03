package com.crowleysimon.podcasts.ui.screens.nowplaying

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.podcasts.playback.SleepTimerPreset
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.icons.FamilyIcons
import com.crowleysimon.podcasts.R

internal data class SleepOption(
    val key: String,
    val label: String,
    val preset: SleepTimerPreset?,
    val extendMinutes: Int?,
    val selected: Boolean,
)

internal fun sleepOptions(
    current: SleepTimerPreset,
    hasChapters: Boolean,
    countdownRunning: Boolean,
    extendOneLabel: String,
    extendFiveLabel: String,
): List<SleepOption> = buildList {
    SleepTimerPreset.entries
        .filter { it != SleepTimerPreset.OFF && it.minutes != null }
        .forEach { preset ->
            add(SleepOption("preset:${preset.name}", preset.label, preset, null, preset == current))
        }
    if (hasChapters) {
        SleepTimerPreset.entries
            .filter { it.chapterCount > 0 }
            .forEach { preset ->
                add(SleepOption("preset:${preset.name}", preset.label, preset, null, preset == current))
            }
    }
    add(
        SleepOption(
            "preset:${SleepTimerPreset.END_OF_EPISODE.name}",
            SleepTimerPreset.END_OF_EPISODE.label,
            SleepTimerPreset.END_OF_EPISODE,
            null,
            current == SleepTimerPreset.END_OF_EPISODE,
        ),
    )
    add(
        SleepOption(
            "preset:${SleepTimerPreset.OFF.name}",
            SleepTimerPreset.OFF.label,
            SleepTimerPreset.OFF,
            null,
            current == SleepTimerPreset.OFF,
        ),
    )
    if (countdownRunning) {
        add(SleepOption("extend:1", extendOneLabel, null, 1, false))
        add(SleepOption("extend:5", extendFiveLabel, null, 5, false))
    }
}

internal fun sleepPresets(hasChapters: Boolean): List<SleepTimerPreset> =
    SleepTimerPreset.entries.filter {
        it != SleepTimerPreset.OFF &&
            (it.minutes != null || it == SleepTimerPreset.END_OF_EPISODE || (hasChapters && it.chapterCount > 0))
    } + SleepTimerPreset.OFF

internal fun nextSleepPreset(
    current: SleepTimerPreset,
    hasChapters: Boolean,
    direction: Int,
): SleepTimerPreset {
    val presets = sleepPresets(hasChapters)
    val index = presets.indexOf(current).coerceAtLeast(0)
    return presets[(index + direction).mod(presets.size)]
}

@Composable
fun SleepPickerScreen(
    onClose: () -> Unit,
    viewModel: NowPlayingViewModel = hiltViewModel(),
) {
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val options = sleepOptions(
        current = playerState.sleepTimerPreset,
        hasChapters = chapters.isNotEmpty(),
        countdownRunning = playerState.sleepTimerRemainingMs != null,
        extendOneLabel = stringResource(R.string.sleep_extend_one),
        extendFiveLabel = stringResource(R.string.sleep_extend_five),
    )
    var selected by remember {
        mutableIntStateOf(options.indexOfFirst { it.selected }.coerceAtLeast(0))
    }
    LaunchedEffect(options) {
        selected = selected.coerceIn(0, options.lastIndex.coerceAtLeast(0))
    }

    val choose: (SleepOption) -> Unit = { option ->
        option.extendMinutes?.let { viewModel.extendSleepTimer(it) }
        option.preset?.let { viewModel.setSleepTimer(it) }
        onClose()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(
            title = stringResource(R.string.title_sleep_timer),
            subtitle = stringResource(R.string.sleep_current, playerState.sleepTimerPreset.label),
        )
        DpadList(
            items = options,
            keyOf = { it.key },
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            onConfirm = choose,
            modifier = Modifier.weight(1f),
        ) { item, focused ->
            FocusableRow(focused = focused, onClick = { choose(item) }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (item.selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    if (item.selected) {
                        Icon(
                            imageVector = FamilyIcons.Check,
                            contentDescription = stringResource(R.string.cd_selected),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        HintBar(hints = emptyList())
    }
}
