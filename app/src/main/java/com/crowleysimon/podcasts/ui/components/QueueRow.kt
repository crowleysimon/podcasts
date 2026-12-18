package com.crowleysimon.podcasts.ui.components

import com.crowleysimon.family.ui.components.FocusableRow

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.data.QueueListItem
import com.crowleysimon.podcasts.ui.format.Formatters

@Composable
fun QueueNowPlayingRow(
    item: QueueListItem,
    positionMs: Long,
    focused: Boolean,
    onClick: () -> Unit,
) {
    val elapsed = Formatters.duration(positionMs / 1000)
    val subtitle = listOf(item.podcastTitle, elapsed).filter { it.isNotEmpty() }.joinToString(" · ")
    FocusableRow(focused = focused, onClick = onClick) {
        Text(
            text = stringResource(R.string.queue_now_playing_row, item.episodeTitle),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun QueueRow(item: QueueListItem, focused: Boolean, onClick: () -> Unit) {
    FocusableRow(focused = focused, onClick = onClick) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ArtworkThumb(
                url = item.imageUrl,
                size = 48.dp,
                modifier = Modifier
                    .padding(end = 12.dp)
                    .testTag("queue-artwork"),
            )
            Text(
                text = "${item.position + 1}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.padding(end = 10.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.episodeTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = item.podcastTitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val duration = Formatters.duration(item.durationSeconds)
            if (duration.isNotEmpty()) {
                Text(
                    text = duration,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
