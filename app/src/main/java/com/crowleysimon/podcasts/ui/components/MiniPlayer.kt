package com.crowleysimon.podcasts.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.family.ui.components.FamilyHintBarStyle
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.HintBar as FamilyHintBar
import com.crowleysimon.family.ui.components.Keycap
import com.crowleysimon.family.ui.components.LocalFamilyHintBarStyle
import com.crowleysimon.family.ui.icons.FamilyIcons
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.playback.PlayerState

@Composable
fun MiniPlayerHost(
    info: MiniPlayerInfo?,
    viewModel: MiniPlayerViewModel,
) {
    val current = info ?: return
    val state by viewModel.playerState.collectAsStateWithLifecycle()
    MiniPlayer(
        state = state,
        episode = current.episode,
        podcastTitle = current.podcastTitle,
        podcastImageUrl = current.podcastImageUrl,
    )
}

@Composable
fun MiniPlayer(
    state: PlayerState,
    episode: EpisodeEntity,
    podcastTitle: String,
    modifier: Modifier = Modifier,
    podcastImageUrl: String? = null,
) {
    val progress = if (state.durationMs > 0) {
        (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f)
    } else {
        0f
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outlineVariant),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mini-player-row")
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkThumb(url = episode.imageUrl ?: podcastImageUrl, size = 36.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 8.dp),
            ) {
                Text(
                    text = episode.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = podcastTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = if (state.isPlaying) FamilyIcons.Pause else FamilyIcons.Play,
                contentDescription = stringResource(
                    if (state.isPlaying) R.string.cd_pause else R.string.cd_play,
                ),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(20.dp)
                    .testTag("play-pause-icon"),
            )
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

/**
 * The shared hint bar, plus a real height budget for [FamilyHintBarStyle.COMPACT].
 *
 * The shared bar's compact mode only swaps `labelMedium` for `labelSmall`, which
 * leaves the two-row grid roughly the same height. Compact therefore keeps all
 * hints but tightens the line box, row padding and bar padding, and caps labels
 * at one line so the setting is visibly smaller. DEFAULT and OFF stay entirely
 * on the shared implementation.
 */
@Composable
fun HintBar(hints: List<Hint>, modifier: Modifier = Modifier) {
    if (LocalFamilyHintBarStyle.current != FamilyHintBarStyle.COMPACT || hints.isEmpty()) {
        FamilyHintBar(hints = hints, modifier = modifier)
        return
    }
    CompactHintBar(hints = hints, modifier = modifier)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CompactHintBar(hints: List<Hint>, modifier: Modifier = Modifier) {
    val textStyle = MaterialTheme.typography.labelSmall.copy(lineHeight = 14.sp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("hint-bar")
            .background(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
            )
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            .padding(horizontal = 14.dp, vertical = 2.dp),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            // Keep the shared bar's narrow-width rule so every hint still
            // renders at the 200 dp binding width.
            if (maxWidth < 212.dp || hints.size <= 1) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    hints.forEach { hint ->
                        CompactHintChip(
                            hint = hint,
                            textStyle = textStyle,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            } else {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    hints.forEach { hint ->
                        CompactHintChip(hint = hint, textStyle = textStyle)
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactHintChip(
    hint: Hint,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .testTag("hint-${hint.key}")
            .focusProperties { canFocus = false }
            .clickable(enabled = hint.onClick != null) { hint.onClick?.invoke() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Keycap(label = hint.key, compact = true, tonal = true)
        Text(
            text = hint.label,
            style = textStyle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
