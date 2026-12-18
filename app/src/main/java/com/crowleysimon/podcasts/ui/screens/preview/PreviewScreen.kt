package com.crowleysimon.podcasts.ui.screens.preview

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.podcasts.ui.components.ArtworkThumb
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.family.ui.input.numberedSemantics
import com.crowleysimon.family.ui.input.shortcutNumberFor
import com.crowleysimon.podcasts.ui.nav.PreviewArgs
import com.crowleysimon.podcasts.R

private data class PreviewAction(val key: String, val label: String, val action: () -> Unit)

internal fun websiteUrl(siteUrl: String?, args: PreviewArgs): String =
    siteUrl ?: args.parsed?.siteUrl ?: args.feedUrl

@Composable
fun PreviewScreen(
    args: PreviewArgs,
    onOpenShow: (String) -> Unit,
    onBack: () -> Unit,
    viewModel: PreviewViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val title by viewModel.title.collectAsStateWithLifecycle()
    val author by viewModel.author.collectAsStateWithLifecycle()
    val description by viewModel.description.collectAsStateWithLifecycle()
    val artworkUrl by viewModel.artworkUrl.collectAsStateWithLifecycle()
    val siteUrl by viewModel.siteUrl.collectAsStateWithLifecycle()
    val episodeCount by viewModel.episodeCount.collectAsStateWithLifecycle()
    val loading by viewModel.loading.collectAsStateWithLifecycle()
    val existingPodcastId by viewModel.existingPodcastId.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    LaunchedEffect(args) { viewModel.load(args) }

    val shareFeedLabel = stringResource(R.string.action_share_feed)
    val actions = listOf(
        PreviewAction(
            key = "subscribe",
            label = stringResource(
                if (existingPodcastId != null) R.string.preview_open_show else R.string.preview_subscribe,
            ),
            action = {
                val existing = existingPodcastId
                if (existing != null) {
                    onOpenShow(existing)
                } else {
                    viewModel.subscribe { id ->
                        if (ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS,
                            ) != PackageManager.PERMISSION_GRANTED
                        ) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        onOpenShow(id)
                    }
                }
            },
        ),
        PreviewAction(
            key = "website",
            label = stringResource(R.string.action_open_website),
            action = { context.startActivity(Intent(Intent.ACTION_VIEW, websiteUrl(siteUrl, args).toUri())) },
        ),
        PreviewAction(
            key = "share",
            label = shareFeedLabel,
            action = {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, args.feedUrl)
                }
                context.startActivity(Intent.createChooser(intent, shareFeedLabel))
            },
        ),
    )

    val indexed = actions.withIndex().toList()

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(
            title = stringResource(R.string.title_preview),
            subtitle = if (loading) stringResource(R.string.preview_loading) else null,
        )
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ArtworkThumb(url = artworkUrl, size = 72.dp)
            Column(modifier = Modifier.padding(start = 12.dp)) {
                Text(
                    text = title ?: args.feedUrl,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                author?.let { value ->
                    Text(
                        text = value,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                args.genre?.let { value ->
                    Text(
                        text = value,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                episodeCount?.let { count ->
                    Text(
                        text = pluralStringResource(R.plurals.preview_episode_count, count, count),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        description?.let { html ->
            Text(
                text = runCatching { AnnotatedString.fromHtml(html).text }.getOrElse { html },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
        DpadList(
            items = indexed,
            keyOf = { it.value.key },
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            onConfirm = { it.value.action() },
            modifier = Modifier.weight(1f),
            numberedItems = indexed.size.coerceAtMost(9),
        ) { entry, focused ->
            val (index, item) = entry
            FocusableRow(
                focused = focused,
                onClick = item.action,
                shortcutNumber = shortcutNumberFor(index),
                hideShortcutSemantics = true,
            ) {
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (item.key == "subscribe") {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier.numberedSemantics(index, item.label),
                )
            }
        }
        HintBar(hints = emptyList())
    }
}
