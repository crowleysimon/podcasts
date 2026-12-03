package com.crowleysimon.podcasts.ui.screens.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.podcasts.R

private data class StatRow(
    val key: String,
    val label: String,
    val value: String,
    val primary: Boolean = false,
)

@Composable
fun StatsScreen(
    onClose: () -> Unit,
    viewModel: StatsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val rows = statsRows(state)

    LaunchedEffect(rows.size) {
        selected = selected.coerceIn(0, rows.lastIndex.coerceAtLeast(0))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.title_stats))
        if (!state.hasData) {
            EmptyState(
                title = stringResource(R.string.stats_empty),
                modifier = Modifier.weight(1f),
            )
        } else {
            DpadList(
                items = rows,
                keyOf = { it.key },
                selectedIndex = selected,
                onSelectedIndexChange = { selected = it },
                onConfirm = {},
                modifier = Modifier.weight(1f),
            ) { row, focused ->
                StatRowView(row = row, focused = focused)
            }
            state.trackingSince?.let { since ->
                Text(
                    text = stringResource(R.string.stats_tracking_since, since),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                )
            }
        }
        HintBar(hints = emptyList())
    }
}

@Composable
private fun statsRows(state: StatsUiState): List<StatRow> = listOf(
    StatRow("listened", stringResource(R.string.stats_time_listened), state.listened, primary = true),
    StatRow("saved", stringResource(R.string.stats_time_saved), state.saved, primary = true),
    StatRow("speed", stringResource(R.string.stats_variable_speed), state.speedSaved),
    StatRow("silence", stringResource(R.string.stats_trimmed_silence), state.silenceSaved),
    StatRow("skip", stringResource(R.string.stats_skipped_intros), state.skipSaved),
    StatRow("finished", stringResource(R.string.stats_episodes_finished), state.episodesFinished.toString()),
)

@Composable
private fun StatRowView(row: StatRow, focused: Boolean) {
    FocusableRow(focused = focused) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = row.label,
                style = if (row.primary) {
                    MaterialTheme.typography.titleMedium
                } else {
                    MaterialTheme.typography.bodyLarge
                },
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = row.value,
                style = if (row.primary) {
                    MaterialTheme.typography.titleMedium
                } else {
                    MaterialTheme.typography.bodyLarge
                },
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
