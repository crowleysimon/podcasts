package com.crowleysimon.podcasts.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.crowleysimon.podcasts.data.EpisodeListItem

@Composable
fun EpisodeArtwork(
    item: EpisodeListItem,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
) {
    ArtworkThumb(
        url = item.episode.imageUrl ?: item.podcastImageUrl,
        size = size,
        modifier = modifier,
    )
}
