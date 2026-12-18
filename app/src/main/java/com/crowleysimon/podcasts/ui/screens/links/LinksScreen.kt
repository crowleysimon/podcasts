package com.crowleysimon.podcasts.ui.screens.links

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.EmptyState
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.podcasts.ui.screens.episode.EpisodeViewModel
import com.crowleysimon.podcasts.R

@Composable
fun LinksScreen(
    episodeId: String,
    onBack: () -> Unit,
    viewModel: EpisodeViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val links by viewModel.links.collectAsStateWithLifecycle()
    var selected by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(episodeId) { viewModel.observe(episodeId) }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(
            title = stringResource(R.string.title_links),
            subtitle = pluralStringResource(R.plurals.links_found, links.size, links.size),
        )
        if (links.isEmpty()) {
            EmptyState(
                title = stringResource(R.string.links_empty),
                modifier = Modifier.weight(1f),
            )
        } else {
            DpadList(
                items = links,
                keyOf = { it.url },
                selectedIndex = selected,
                onSelectedIndexChange = { selected = it },
                onConfirm = { link ->
                    context.startActivity(Intent(Intent.ACTION_VIEW, link.url.toUri()))
                },
                modifier = Modifier.weight(1f),
            ) { link, focused ->
                FocusableRow(
                    focused = focused,
                    onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, link.url.toUri())) },
                ) {
                    Text(
                        text = link.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = link.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        HintBar(hints = emptyList())
    }
}
