package com.crowleysimon.podcasts.ui.screens.chapters

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.podcasts.data.ChapterEntity
import com.crowleysimon.podcasts.feed.ChapterRefresher
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.podcasts.ui.format.Formatters
import com.crowleysimon.podcasts.ui.screens.episode.EpisodeViewModel
import com.crowleysimon.podcasts.R

internal fun chapterSourceLabel(raw: String?, podcastingLabel: String, id3Label: String): String = when (raw) {
    null -> ""
    ChapterRefresher.CHAPTER_SOURCE -> podcastingLabel
    "ID3" -> id3Label
    else -> raw.lowercase().replace('_', ' ')
}

internal fun chapterProgress(positionMs: Long, startMs: Long, endMs: Long?): Float {
    if (endMs == null || endMs <= startMs) return 0f
    return ((positionMs - startMs).toFloat() / (endMs - startMs)).coerceIn(0f, 1f)
}

@Composable
internal fun ChaptersHeader(rawSource: String?) {
    ScreenHeader(
            title = stringResource(R.string.title_chapters),
            subtitle = chapterSourceLabel(
                rawSource,
                stringResource(R.string.chapters_source_podcasting),
                stringResource(R.string.chapters_source_id3),
            ),
        )
}

@Composable
internal fun ChapterRow(
    chapter: ChapterEntity,
    current: Boolean,
    progress: Float,
    focused: Boolean,
    onClick: () -> Unit,
) {
    FocusableRow(focused = focused, onClick = onClick) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (current) {
                Box(
                    modifier = Modifier
                        .testTag("chapter-current-marker")
                        .padding(end = 8.dp)
                        .width(3.dp)
                        .height(24.dp)
                        .background(
                            MaterialTheme.colorScheme.primary,
                            RoundedCornerShape(2.dp),
                        ),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = chapter.title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (current) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    )
                }
            }
            Text(
                text = Formatters.duration(chapter.startMs / 1000),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun ChaptersScreen(
    episodeId: String,
    onBack: () -> Unit,
    onSeek: () -> Unit,
    viewModel: EpisodeViewModel = hiltViewModel(),
) {
    val chapters by viewModel.chapters.collectAsStateWithLifecycle()
    val playerState by viewModel.playerState.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(episodeId) { viewModel.observe(episodeId) }

    val currentIndex = chapters.indexOfLast { it.startMs <= playerState.positionMs }

    Column(modifier = Modifier.fillMaxSize()) {
        ChaptersHeader(chapters.firstOrNull()?.source)
        if (chapters.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.chapters_empty),
                modifier = Modifier.weight(1f),
            )
        } else {
            DpadList(
                items = chapters,
                keyOf = { it.id },
                selectedIndex = selected,
                onSelectedIndexChange = { selected = it },
                onConfirm = { chapter ->
                    viewModel.seekToChapter(chapter.startMs)
                    onSeek()
                },
                modifier = Modifier.weight(1f),
            ) { chapter, focused ->
                val index = chapters.indexOf(chapter)
                val endMs = chapters.getOrNull(index + 1)?.startMs
                    ?: playerState.durationMs.takeIf { it > chapter.startMs }
                ChapterRow(
                    chapter = chapter,
                    current = index == currentIndex,
                    progress = chapterProgress(playerState.positionMs, chapter.startMs, endMs),
                    focused = focused,
                    onClick = {
                        viewModel.seekToChapter(chapter.startMs)
                        onSeek()
                    },
                )
            }
        }
        HintBar(hints = emptyList())
    }
}
