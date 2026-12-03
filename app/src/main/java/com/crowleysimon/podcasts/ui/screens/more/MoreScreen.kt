package com.crowleysimon.podcasts.ui.screens.more

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.podcasts.feed.OpmlFeed
import com.crowleysimon.podcasts.R
import com.crowleysimon.family.ui.components.HintBar
import com.crowleysimon.podcasts.ui.components.MoreAction
import com.crowleysimon.podcasts.ui.components.MoreActionList
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.screens.opml.OpmlViewModel
import com.crowleysimon.podcasts.ui.theme.LocalPodcastsAccents

internal fun failedFeedActions(
    feeds: List<OpmlFeed>,
    retryLabel: String,
    onRetry: (OpmlFeed) -> Unit,
): List<MoreAction> = feeds.mapIndexed { index, feed ->
    MoreAction(
        key = "retry:$index:${feed.xmlUrl}",
        label = retryLabel.format(feed.title),
        action = { onRetry(feed) },
        error = true,
    )
}

@Composable
fun MoreScreen(
    onSearch: () -> Unit,
    onQueue: () -> Unit,
    onSubscriptions: () -> Unit,
    onDownloads: () -> Unit,
    onAddUrl: () -> Unit,
    onSettings: () -> Unit,
    onClose: () -> Unit,
    controller: AppController? = null,
    viewModel: OpmlViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val status by viewModel.status.collectAsStateWithLifecycle()
    val statusOk by viewModel.statusOk.collectAsStateWithLifecycle()
    val failedFeeds by viewModel.failedFeeds.collectAsStateWithLifecycle()

    val pendingOpmlImport = controller?.pendingOpmlImport
    LaunchedEffect(pendingOpmlImport?.requestId) {
        val pending = pendingOpmlImport ?: return@LaunchedEffect
        controller.consumeOpmlImport(pending.requestId)
        viewModel.import(context.contentResolver, pending.uriString.toUri())
    }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            viewModel.import(
                context.contentResolver,
                it,
            )
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/xml"),
    ) { uri ->
        uri?.let { viewModel.export(context.contentResolver, it) }
    }

    val actions = buildList {
        add(MoreAction("refresh", stringResource(R.string.more_refresh_now), { viewModel.refreshNow() }))
        add(MoreAction("queue", stringResource(R.string.title_queue), onQueue))
        add(MoreAction("subscriptions", stringResource(R.string.title_subscriptions), onSubscriptions))
        add(MoreAction("downloads", stringResource(R.string.title_downloads), onDownloads))
        add(MoreAction("addurl", stringResource(R.string.more_add_by_url), onAddUrl))
        add(
            MoreAction(
                "import",
                stringResource(R.string.more_import_opml),
                { importLauncher.launch(arrayOf("text/xml", "application/xml", "*/*")) },
            ),
        )
        add(MoreAction("export", stringResource(R.string.more_export_opml), { exportLauncher.launch("podcasts.opml") }))
        add(MoreAction("settings", stringResource(R.string.title_settings), onSettings))
        add(MoreAction("search", stringResource(R.string.title_search), onSearch))
        addAll(failedFeedActions(failedFeeds, stringResource(R.string.more_failed_feed_retry), viewModel::retry))
    }
    var selected by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(actions.size) {
        selected = selected.coerceIn(0, actions.lastIndex.coerceAtLeast(0))
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.title_more))
        MoreActionList(
            actions = actions,
            selectedIndex = selected,
            onSelectedIndexChange = { selected = it },
            modifier = Modifier.weight(1f),
        )
        status?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = if (statusOk) {
                    LocalPodcastsAccents.current.success
                } else {
                    MaterialTheme.colorScheme.error
                },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
        HintBar(hints = emptyList())
    }
}
