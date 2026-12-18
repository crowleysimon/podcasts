package com.crowleysimon.podcasts.ui.screens.episode

import android.content.Intent
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.reader.ArticleBlock
import com.crowleysimon.podcasts.ui.components.ArtworkThumb
import com.crowleysimon.family.ui.components.ConfirmDialog
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.podcasts.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.components.SectionHeader
import com.crowleysimon.podcasts.ui.components.chapterLabel
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor
import com.crowleysimon.podcasts.ui.format.Formatters
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.HardwareKey
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.Screen
import com.crowleysimon.podcasts.ui.theme.LocalPodcastsAccents
import com.crowleysimon.podcasts.R
import kotlinx.coroutines.launch

private sealed interface EpisodeDetailItem {
    data class Action(val index: Int, val id: String, val label: String) : EpisodeDetailItem
    data class Chapter(val index: Int, val title: String, val startMs: Long) : EpisodeDetailItem
    data class Notes(val index: Int, val block: ArticleBlock) : EpisodeDetailItem
    data object NotesHeader : EpisodeDetailItem
}

private const val PLAY_ACTION_ID = "play"

private fun EpisodeDetailItem.key(): String = when (this) {
    is EpisodeDetailItem.Action -> "action:${id}"
    is EpisodeDetailItem.Chapter -> "chapter:${startMs}"
    is EpisodeDetailItem.Notes -> "notes:${index}"
    EpisodeDetailItem.NotesHeader -> "notes-header"
}

@Composable
fun EpisodeScreen(
    episodeId: String,
    navigator: Navigator,
    controller: AppController,
    viewModel: EpisodeViewModel = hiltViewModel(),
) {
    val now by viewModel.now.collectAsStateWithLifecycle()
    val episode by viewModel.episode.collectAsStateWithLifecycle()
    val podcast by viewModel.podcast.collectAsStateWithLifecycle()
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val blocks by viewModel.blocks.collectAsStateWithLifecycle()
    val links by viewModel.links.collectAsStateWithLifecycle()
    val queued by viewModel.queued.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    val warning by viewModel.warning.collectAsStateWithLifecycle()
    val listFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var confirmDeleteDownload by remember { mutableStateOf(false) }

    LaunchedEffect(episodeId) { viewModel.observe(episodeId) }

    val current = episode ?: return
    val isCurrent = playerState.currentEpisodeId == episodeId
    val isPlayingCurrent = isCurrent && playerState.isPlaying
    val notes = blocks

    val shareEpisodeLabel = stringResource(R.string.action_share_episode)
    val actions = buildList {
        add(
            "play" to stringResource(
                if (isPlayingCurrent) R.string.episode_action_pause else R.string.episode_action_play,
            ),
        )
        if (!isPlayingCurrent) {
            add(
                "queue" to stringResource(
                    if (queued) R.string.episode_action_remove_from_queue else R.string.episode_action_add_to_queue,
                ),
            )
        }
        add("download" to downloadLabel(current))
        add(
            "mark" to stringResource(
                if (current.played) R.string.episode_action_mark_unplayed else R.string.episode_action_mark_played,
            ),
        )
        add("share" to shareEpisodeLabel)
        if (!isPlayingCurrent) {
            add("top" to stringResource(R.string.episode_action_move_to_top))
        }
        if (links.isNotEmpty()) {
            add("links" to stringResource(R.string.episode_action_links, links.size))
        }
        if (current.link != null) {
            add("page" to stringResource(R.string.action_open_episode_page))
        }
    }

    val items = buildList {
        actions.forEachIndexed { index, (id, label) ->
            add(EpisodeDetailItem.Action(index, id, label))
        }
        chapters.forEachIndexed { index, chapter ->
            add(EpisodeDetailItem.Chapter(index, chapter.title, chapter.startMs))
        }
        if (notes.isNotEmpty()) {
            add(EpisodeDetailItem.NotesHeader)
            notes.forEachIndexed { index, block -> add(EpisodeDetailItem.Notes(index, block)) }
        }
    }

    // Restore action rows by id, not index: starting playback removes the
    // Queue row, so restoring index 1 would land on Delete download instead.
    // Chapters and notes keep the index-based memory they had before.
    val fallbackIndex = items.indexOfFirst {
        it is EpisodeDetailItem.Action && it.id == "play"
    }.coerceAtLeast(0)
    var selectedIndex by rememberSaveable { mutableIntStateOf(0) }
    var selectedActionId by rememberSaveable { mutableStateOf<String?>(PLAY_ACTION_ID) }
    val selectedAction = selectedActionId
    val resolvedIndex = if (selectedAction != null) {
        items.indexOfFirst {
            it is EpisodeDetailItem.Action && it.id == selectedAction
        }.takeIf { it >= 0 } ?: fallbackIndex
    } else {
        selectedIndex.coerceIn(0, items.lastIndex.coerceAtLeast(0))
    }

    LaunchedEffect(items, current.downloadState, selectedActionId) {
        val actionId = selectedActionId
        if (actionId == null) {
            selectedIndex = selectedIndex.coerceIn(0, items.lastIndex.coerceAtLeast(0))
            return@LaunchedEffect
        }
        val match = items.indexOfFirst {
            it is EpisodeDetailItem.Action && it.id == actionId
        }
        val target = if (match >= 0) match else fallbackIndex
        if (target != selectedIndex) selectedIndex = target
        val targetId = (items.getOrNull(target) as? EpisodeDetailItem.Action)?.id
        if (targetId != null && targetId != actionId) selectedActionId = targetId
    }

    val runAction: (String) -> Unit = { id ->
        when (id) {
            "play" -> viewModel.play()
            "queue" -> if (queued) viewModel.removeFromQueue() else viewModel.addToQueue()
            "download" -> if (current.downloadState == DownloadState.DOWNLOADED.name) {
                confirmDeleteDownload = true
            } else {
                viewModel.download()
            }

            "mark" -> viewModel.setPlayed(!current.played)
            "share" -> {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, current.link ?: current.audioUrl)
                }
                context.startActivity(Intent.createChooser(intent, shareEpisodeLabel))
            }

            "top" -> viewModel.moveToTop()
            "links" -> navigator.push(Screen.Links(episodeId))
            "page" -> current.link?.let { link ->
                context.startActivity(Intent(Intent.ACTION_VIEW, link.toUri()))
            }
        }
    }

    val activate: (EpisodeDetailItem) -> Unit = { item ->
        when (item) {
            is EpisodeDetailItem.Action -> runAction(item.id)
            is EpisodeDetailItem.Chapter -> {
                viewModel.seekToChapter(item.startMs)
                navigator.push(Screen.NowPlaying)
            }

            else -> Unit
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = current.title, subtitle = podcast?.title, stacked = true)
        warning?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
        Text(
            text = listOfNotNull(
                Formatters.relativeTime(
                    context = LocalContext.current,
                    epochMillis = current.publishedAt ?: current.firstSeenAt,
                    now = now,
                ),
                Formatters.duration(current.durationSeconds).takeIf { it.isNotEmpty() },
                current.seasonNumber?.let { "S$it" },
                current.episodeNumber?.let { "E$it" },
            ).joinToString(" · "),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
        )
        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        Spacer(modifier = Modifier.height(4.dp))
        DpadList(
            items = items,
            keyOf = { it.key() },
            selectedIndex = resolvedIndex,
            onSelectedIndexChange = { index ->
                selectedIndex = index
                selectedActionId = (items.getOrNull(index) as? EpisodeDetailItem.Action)?.id
            },
            onConfirm = activate,
            modifier = Modifier.weight(1f),
            focusRequester = listFocus,
            numberedItems = actions.size.coerceAtMost(9),
            isSelectable = { it !is EpisodeDetailItem.NotesHeader },
            listState = listState,
            onVerticalMove = { index, down ->
                if (items.getOrNull(index) is EpisodeDetailItem.Notes) {
                    val info = listState.layoutInfo
                    val viewportHeight = info.viewportSize.height
                    val item = info.visibleItemsInfo.firstOrNull { it.index == index }
                    if (item == null) {
                        false
                    } else {
                        val step = (viewportHeight * 2 / 3).coerceAtLeast(1)
                        val delta = if (down) {
                            (item.offset + item.size - viewportHeight).coerceAtMost(step)
                        } else {
                            (-item.offset).coerceAtMost(step)
                        }
                        if (delta > 0) {
                            scope.launch { listState.scrollBy(delta.toFloat()) }
                            true
                        } else {
                            false
                        }
                    }
                } else {
                    false
                }
            },
        ) { item, focused ->
            // The dialog owns focus while it is open, so the row behind it must not.
            when (item) {
                is EpisodeDetailItem.Action -> FocusableRow(
                    focused = focused && !confirmDeleteDownload,
                    onClick = { runAction(item.id) },
                    shortcutNumber = shortcutNumberFor(item.index),
                    hideShortcutSemantics = true,
                ) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = actionColor(item.id, current, queued),
                        modifier = Modifier.numberedSemantics(item.index, item.label),
                    )
                }

                is EpisodeDetailItem.Chapter -> FocusableRow(
                    focused = focused && !confirmDeleteDownload,
                    onClick = {
                        viewModel.seekToChapter(item.startMs)
                        navigator.push(Screen.NowPlaying)
                    },
                ) {
                    Text(
                        text = chapterLabel(item.index, item.title),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                is EpisodeDetailItem.Notes -> NotesBlock(
                    block = item.block,
                    focused = focused && !confirmDeleteDownload,
                )

                EpisodeDetailItem.NotesHeader -> SectionHeader(title = stringResource(R.string.episode_show_notes))
            }
        }
        HintBar(
            hints = listOf(
                Hint("Call", stringResource(R.string.hint_play_pause), { viewModel.togglePlayPause() }),
                Hint("#", stringResource(R.string.hint_player), { controller.handleKey(HardwareKey.Pound) }),
            ),
        )
    }

    if (confirmDeleteDownload) {
        ConfirmDialog(
            title = stringResource(R.string.episode_download_delete),
            message = stringResource(R.string.episode_download_delete_message),
            confirmLabel = stringResource(R.string.episode_download_delete_confirm),
            cancelLabel = stringResource(R.string.common_cancel),
            onConfirm = {
                confirmDeleteDownload = false
                viewModel.deleteDownload()
            },
            onDismiss = { confirmDeleteDownload = false },
        )
    }
}

@Composable
private fun actionColor(id: String, episode: EpisodeEntity, queued: Boolean): androidx.compose.ui.graphics.Color =
    when (id) {
        "download" -> when (episode.downloadState) {
            DownloadState.DOWNLOADED.name -> LocalPodcastsAccents.current.success
            DownloadState.FAILED.name -> MaterialTheme.colorScheme.error
            DownloadState.DOWNLOADING.name, DownloadState.QUEUED.name -> MaterialTheme.colorScheme.secondary
            else -> MaterialTheme.colorScheme.onSurface
        }

        "queue" -> if (queued) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurface
    }

@Composable
private fun downloadLabel(episode: EpisodeEntity): String = when (episode.downloadState) {
    DownloadState.QUEUED.name -> stringResource(R.string.episode_download_queued)
    DownloadState.DOWNLOADING.name -> {
        val total = episode.downloadTotalBytes
        if (total != null && total > 0) {
            stringResource(
                R.string.episode_download_progress,
                (episode.downloadedBytes * 100 / total).toInt(),
            )
        } else {
            stringResource(R.string.episode_download_downloading)
        }
    }

    DownloadState.DOWNLOADED.name -> stringResource(R.string.episode_download_delete)
    DownloadState.FAILED.name -> stringResource(
        R.string.episode_download_retry,
        episode.downloadError ?: stringResource(R.string.episode_download_failed),
    )

    else -> stringResource(R.string.episode_download_download)
}

@Composable
private fun NotesBlock(block: ArticleBlock, focused: Boolean) {
    // A note block is a D-pad selection target (and scroll region) even though
    // OK runs no action, so it gets the same ring and selected semantics as a row.
    FocusableRow(focused = focused, horizontalContentPadding = 0.dp) {
        when (block) {
            is ArticleBlock.Heading -> Text(
                text = htmlText(block.html),
                style = when (block.level) {
                    1 -> MaterialTheme.typography.headlineSmall
                    2 -> MaterialTheme.typography.titleLarge
                    else -> MaterialTheme.typography.titleMedium
                },
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )

            is ArticleBlock.Paragraph -> Text(
                text = htmlText(block.html),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )

            is ArticleBlock.ListItem -> Text(
                text = stringResource(R.string.episode_note_bullet, htmlText(block.html)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 1.dp, bottom = 1.dp),
            )

            is ArticleBlock.Quote -> Text(
                text = htmlText(block.html),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )

            is ArticleBlock.Image -> Text(
                text = stringResource(R.string.episode_note_image, block.alt.orEmpty()).trim(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
    }
}

private fun htmlText(html: String): String =
    runCatching { AnnotatedString.fromHtml(html).text }.getOrElse { html }
