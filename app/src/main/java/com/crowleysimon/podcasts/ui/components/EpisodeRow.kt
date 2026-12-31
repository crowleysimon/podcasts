package com.crowleysimon.podcasts.ui.components

import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.theme.FamilyTheme

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeListItem
import com.crowleysimon.podcasts.network.FeedUrl
import com.crowleysimon.podcasts.ui.format.Formatters
import com.crowleysimon.podcasts.ui.theme.LocalPodcastsAccents

@Composable
fun EpisodeRow(
    item: EpisodeListItem,
    focused: Boolean,
    now: Long,
    showArtwork: Boolean = true,
    showPodcastTitle: Boolean = true,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    onClick: () -> Unit,
) {
    val episode = item.episode
    BoxWithConstraints {
        // Below 240dp the 6dp + 10dp side paddings, the 48dp artwork and its
        // 12dp gap left the title column only ~108dp, which broke the title
        // one word per line and squeezed the metadata line's trailing segment
        // with no ellipsis. Narrow rows shrink the artwork and the content
        // padding so the column keeps at least 120dp; at and above 240dp the
        // geometry is unchanged.
        val narrow = maxWidth < 240.dp
        val colors = FamilyTheme.colors
        FocusableRow(
            focused = focused,
            modifier = Modifier.testTag("episode-row"),
            horizontalContentPadding = if (narrow) 6.dp else 11.dp,
            onClick = onClick,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showArtwork) {
                    EpisodeArtwork(
                        item = item,
                        size = if (narrow) 40.dp else 46.dp,
                        modifier = Modifier
                            .padding(end = if (narrow) 8.dp else 10.dp)
                            .testTag("episode-artwork"),
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("episode-title-column"),
                ) {
                    Text(
                        text = episode.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (showPodcastTitle) {
                        Text(
                            text = item.podcastTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (focused) colors.textSecondaryFocused else colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("podcast-title"),
                        )
                    }
                    Row {
                        Text(
                            text = Formatters.relativeTime(
                                context = LocalContext.current,
                                episode.publishedAt ?: episode.firstSeenAt,
                                now,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (focused) colors.textSecondaryFocused else colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            // The date is measured after the remaining time
                            // and duration, so it yields space to them first.
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        val remaining = remainingLabel(episode)
                        if (remaining != null) {
                            Text(
                                text = stringResource(R.string.episode_remaining_suffix, remaining),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        val duration = Formatters.duration(episode.durationSeconds)
                        if (duration.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.episode_duration_suffix, duration),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (focused) colors.textSecondaryFocused else colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (isCurrent) {
                        StateIcon(
                            imageVector = if (isPlaying) NowPlayingBadge else NowPlayingPausedBadge,
                            contentDescription = stringResource(
                                if (isPlaying) R.string.cd_playing else R.string.cd_paused,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (!FeedUrl.isHttps(episode.audioUrl)) {
                        StateBadge(
                            text = stringResource(R.string.episode_insecure_url),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                    when (episode.downloadState) {
                        DownloadState.DOWNLOADED.name -> StateIcon(
                            imageVector = DownloadedBadge,
                            contentDescription = stringResource(R.string.cd_downloaded),
                            color = MaterialTheme.colorScheme.secondary,
                        )

                        DownloadState.DOWNLOADING.name -> StateIcon(
                            imageVector = DownloadingBadge,
                            contentDescription = stringResource(R.string.cd_downloading),
                            color = MaterialTheme.colorScheme.secondary,
                        )

                        DownloadState.QUEUED.name -> StateIcon(
                            imageVector = DownloadingBadge,
                            contentDescription = stringResource(R.string.cd_download_queued),
                            color = MaterialTheme.colorScheme.secondary,
                        )

                        DownloadState.FAILED.name -> StateIcon(
                            imageVector = DownloadFailedBadge,
                            contentDescription = stringResource(R.string.cd_download_failed),
                            color = MaterialTheme.colorScheme.error,
                        )

                        else -> Unit
                    }
                    if (episode.played) {
                        StateIcon(
                            imageVector = PlayedBadge,
                            contentDescription = stringResource(R.string.cd_played),
                            color = LocalPodcastsAccents.current.success,
                        )
                    }
                    if (item.queued) {
                        StateIcon(
                            imageVector = QueuedBadge,
                            contentDescription = stringResource(R.string.cd_queued),
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StateIcon(
    imageVector: ImageVector,
    contentDescription: String,
    color: Color,
) {
    Icon(
        imageVector = imageVector,
        contentDescription = contentDescription,
        tint = color,
        modifier = Modifier
            .padding(top = 2.dp)
            .size(16.dp),
    )
}

@Composable
private fun StateBadge(
    text: String,
    color: Color,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.labelMedium,
) {
    Text(
        text = text,
        style = style,
        color = color,
        modifier = Modifier.padding(top = 2.dp),
    )
}

private fun remainingLabel(episode: EpisodeEntity): String? {
    if (episode.played || episode.playbackPositionMs <= 0) return null
    val duration = episode.durationSeconds ?: return null
    if (duration <= 0) return null
    return Formatters.remaining(duration - episode.playbackPositionMs / 1000)
}
