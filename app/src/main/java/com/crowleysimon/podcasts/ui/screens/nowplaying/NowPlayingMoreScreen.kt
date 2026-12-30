package com.crowleysimon.podcasts.ui.screens.nowplaying

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.podcasts.ui.components.MoreAction
import com.crowleysimon.podcasts.ui.components.MoreActionList
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.podcasts.R

@Composable
fun NowPlayingMoreScreen(
    onClose: () -> Unit,
    onOpenPodcast: (podcastId: String) -> Unit,
    viewModel: NowPlayingViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val episode by viewModel.episode.collectAsStateWithLifecycle()
    val current = episode ?: return
    val shareEpisodeLabel = stringResource(R.string.action_share_episode)

    NowPlayingMoreContent(
        episode = current,
        onMarkPlayed = { viewModel.markPlayed(current.id, !current.played) },
        onShare = {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, current.link ?: current.audioUrl)
            }
            context.startActivity(Intent.createChooser(intent, shareEpisodeLabel))
        },
        onOpenPage = {
            current.link?.let { link ->
                context.startActivity(Intent(Intent.ACTION_VIEW, link.toUri()))
            }
        },
        onOpenPodcast = { onOpenPodcast(current.podcastId) },
        onClose = onClose,
    )
}

@Composable
internal fun NowPlayingMoreContent(
    episode: EpisodeEntity,
    onMarkPlayed: () -> Unit,
    onShare: () -> Unit,
    onOpenPage: () -> Unit,
    onOpenPodcast: () -> Unit,
    onClose: () -> Unit,
) {
    var selected by rememberSaveable { mutableIntStateOf(0) }
    val actions = buildList {
        add(
            MoreAction(
                "played",
                stringResource(if (episode.played) R.string.episode_action_mark_unplayed else R.string.episode_action_mark_played),
                onMarkPlayed,
            ),
        )
        add(MoreAction("share", stringResource(R.string.action_share_episode), onShare))
        if (episode.link != null) {
            add(MoreAction("page", stringResource(R.string.action_open_episode_page), onOpenPage))
        }
        add(MoreAction("podcast", stringResource(R.string.action_go_to_podcast), onOpenPodcast))
    }

    LaunchedEffect(actions.size) {
        selected = selected.coerceIn(0, actions.lastIndex.coerceAtLeast(0))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.title_episode_options), subtitle = episode.title)
        MoreActionList(
            actions = actions,
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            modifier = Modifier.weight(1f),
        )
        HintBar(hints = emptyList())
    }
}
