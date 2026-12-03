package com.crowleysimon.podcasts.ui.screens.nowplaying

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.podcasts.playback.PLAYBACK_SPEED_PRESETS
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.podcasts.R

internal data class SpeedOption(val label: String, val speed: Float?)

internal fun speedOptions(overrideActive: Boolean, resetLabel: String): List<SpeedOption> =
    PLAYBACK_SPEED_PRESETS.map { SpeedOption("${it}×", it) } +
        if (overrideActive) listOf(SpeedOption(resetLabel, null)) else emptyList()

@Composable
fun SpeedPickerScreen(
    onClose: () -> Unit,
    viewModel: NowPlayingViewModel = hiltViewModel(),
) {
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val episode by viewModel.episode.collectAsStateWithLifecycle()
    val options = speedOptions(
        overrideActive = episode?.speedOverride != null,
        resetLabel = stringResource(R.string.speed_reset_default),
    )
    var selected by remember {
        mutableIntStateOf(
            options.indexOfFirst { option ->
                option.speed?.let { kotlin.math.abs(it - playerState.speed) < 0.005f } == true
            }.coerceAtLeast(0),
        )
    }

    val choose: (SpeedOption) -> Unit = { option ->
        if (option.speed != null) viewModel.setSpeed(option.speed) else viewModel.resetSpeedToDefault()
        onClose()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(
            title = stringResource(R.string.title_playback_speed),
            subtitle = stringResource(R.string.speed_current, playerState.speed.toString()),
        )
        DpadList(
            items = options,
            keyOf = { it.label },
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            onConfirm = choose,
            modifier = Modifier.weight(1f),
        ) { item, focused ->
            FocusableRow(focused = focused, onClick = { choose(item) }) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (item.speed == null) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        }
        HintBar(hints = emptyList())
    }
}
