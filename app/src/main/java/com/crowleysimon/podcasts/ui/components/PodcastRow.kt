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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.data.PodcastWithCounts
import com.crowleysimon.podcasts.ui.format.Formatters

@Composable
fun PodcastRow(item: PodcastWithCounts, focused: Boolean, onClick: () -> Unit) {
    FocusableRow(focused = focused, onClick = onClick) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            ArtworkThumb(url = item.podcast.imageUrl, size = 48.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp),
            ) {
                Text(
                    text = item.podcast.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                item.podcast.author?.let { author ->
                    Text(
                        text = author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.podcast.autoDownload || !item.podcast.notifyNewEpisodes) {
                    val autoDownloadLabel = stringResource(R.string.podcast_auto_download)
                    val notifyOffLabel = stringResource(R.string.podcast_notify_off)
                    Text(
                        text = buildString {
                            if (item.podcast.autoDownload) append(autoDownloadLabel).append(' ')
                            if (!item.podcast.notifyNewEpisodes) append(notifyOffLabel)
                        }.trim(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                item.podcast.errorMessage?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                if (item.unplayedCount > 0) {
                    Text(
                        text = "${item.unplayedCount}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (item.downloadedBytes > 0) {
                    Text(
                        text = Formatters.bytes(item.downloadedBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }
    }
}
