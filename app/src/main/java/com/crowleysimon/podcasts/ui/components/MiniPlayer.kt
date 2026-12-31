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
import com.crowleysimon.family.ui.components.HardwareProgressBar
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.family.ui.components.Softkey
import com.crowleysimon.family.ui.components.SoftkeyBar
import com.crowleysimon.family.ui.icons.FamilyIcons
import com.crowleysimon.family.ui.theme.FamilyTheme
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
    val colors = FamilyTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceSubtle),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.divider),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("mini-player-row")
                .padding(horizontal = 11.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkThumb(url = episode.imageUrl ?: podcastImageUrl, size = 34.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 8.dp),
            ) {
                Text(
                    text = episode.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = podcastTitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                imageVector = if (state.isPlaying) FamilyIcons.Pause else FamilyIcons.Play,
                contentDescription = stringResource(
                    if (state.isPlaying) R.string.cd_pause else R.string.cd_play,
                ),
                tint = colors.accent,
                modifier = Modifier
                    .size(20.dp)
                    .testTag("play-pause-icon"),
            )
        }
        HardwareProgressBar(progress = progress, modifier = Modifier.fillMaxWidth())
    }
}

/**
 * Compatibility adapter forwarding legacy `HintBar(hints)` calls to the v2
 * 3-zone [SoftkeyBar] (which natively supports DEFAULT, COMPACT, and OFF).
 */
@Composable
fun HintBar(hints: List<Hint>, modifier: Modifier = Modifier) {
    val softkeys = hints.take(3).map { Softkey(it.key, it.label, it.onClick) }
    when (softkeys.size) {
        0 -> SoftkeyBar(modifier = modifier)
        1 -> SoftkeyBar(center = softkeys[0], modifier = modifier)
        2 -> SoftkeyBar(left = softkeys[0], right = softkeys[1], modifier = modifier)
        else -> SoftkeyBar(left = softkeys[0], center = softkeys[1], right = softkeys[2], modifier = modifier)
    }
}
