package com.crowleysimon.podcasts.ui.screens.addurl

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import com.crowleysimon.family.ui.input.isInitialPress
import com.crowleysimon.family.ui.input.literalDigit
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.components.FocusableRow
import com.crowleysimon.family.ui.components.Hint
import com.crowleysimon.podcasts.ui.components.HintBar
import com.crowleysimon.family.ui.components.ScreenHeader
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.PreviewArgs
import com.crowleysimon.podcasts.R

@Composable
fun AddUrlScreen(
    controller: AppController,
    onPreview: (PreviewArgs) -> Unit,
    onOpenShow: (String) -> Unit,
    onClose: () -> Unit,
    viewModel: AddUrlViewModel = hiltViewModel(),
) {
    val url by viewModel.url.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val previewArgs by viewModel.previewArgs.collectAsStateWithLifecycle()
    val existingPodcastId by viewModel.existingPodcastId.collectAsStateWithLifecycle()
    var fieldFocused by remember { mutableStateOf(false) }
    val urlFocus = remember { FocusRequester() }
    val actionFocus = remember { FocusRequester() }

    DisposableEffect(Unit) {
        controller.hardwareShortcutsEnabled = false
        onDispose { controller.hardwareShortcutsEnabled = true }
    }
    LaunchedEffect(Unit) { urlFocus.requestFocus() }

    val pendingFeedUrl = controller.pendingFeedUrl
    LaunchedEffect(pendingFeedUrl?.requestId) {
        val pending = pendingFeedUrl ?: return@LaunchedEffect
        controller.consumeFeedUrl(pending.requestId)
        viewModel.setUrl(pending.url)
        viewModel.submit()
    }

    val confirm = {
        when {
            existingPodcastId != null -> onOpenShow(existingPodcastId!!)
            previewArgs != null -> onPreview(previewArgs!!)
            else -> viewModel.submit()
        }
    }

    // The action row and the hint bar both name what OK does next: Fetch
    // until a feed is in hand, Open once there is somewhere to go.
    val openable = previewArgs != null || existingPodcastId != null
    val actionLabel = if (openable) R.string.hint_open else R.string.addurl_fetch

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader(title = stringResource(R.string.title_add_by_url))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp),
        ) {
            Text(text = stringResource(R.string.addurl_field_prefix), style = MaterialTheme.typography.bodyLarge)
            BasicTextField(
                value = url,
                onValueChange = viewModel::setUrl,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(
                    onGo = { confirm() },
                    onDone = { confirm() },
                ),
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(urlFocus)
                    .onFocusChanged { fieldFocused = it.isFocused }
                    .onPreviewKeyEvent { event ->
                        val digit = event.key.literalDigit()
                        if (event.type == KeyEventType.KeyDown && digit != null) {
                            // The T9 IME remaps keypad digits to letters before
                            // the field sees them, silently corrupting feed URLs
                            // like /feed2.xml?id=123, so the field types the
                            // digit itself and consumes the key. Read the live
                            // draft: the composed url can lag a fast sequence.
                            // A held digit consumes without appending.
                            if (isInitialPress(event.nativeKeyEvent.repeatCount)) {
                                viewModel.setUrl(viewModel.url.value + digit)
                            }
                            true
                        } else if (event.type == KeyEventType.KeyDown &&
                            isInitialPress(event.nativeKeyEvent.repeatCount) &&
                            (event.key == Key.DirectionCenter || event.key == Key.Enter)
                        ) {
                            // Adding the feed is an action, so a held OK must not add it twice.
                            confirm()
                            true
                        } else if (event.type == KeyEventType.KeyDown &&
                            event.key == Key.DirectionDown
                        ) {
                            // Down remains the raw-key fallback, handing focus to
                            // a row so the IME drops and raw OK runs there.
                            actionFocus.requestFocus()
                            true
                        } else {
                            false
                        }
                    },
            )
        }
        status?.let { state ->
            Text(
                text = stringResource(
                    when (state) {
                        AddUrlStatus.Fetching -> R.string.addurl_fetching
                        AddUrlStatus.HttpsRequired -> R.string.addurl_https_only
                        AddUrlStatus.LoadFailed -> R.string.addurl_load_failed
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (state is AddUrlStatus.HttpsRequired || state is AddUrlStatus.LoadFailed) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }
        // The one row the field's Down hands focus to. It carries the confirm
        // action, so once the field is behind it raw OK works — the IME has
        // dropped — and while it owns focus the bar shows OK/Back again.
        DpadList(
            items = listOf(Unit),
            keyOf = { "action" },
            selectedIndex = 0,
            onSelectedIndexChange = {},
            onConfirm = { confirm() },
            modifier = Modifier.testTag("addurl-action"),
            focusRequester = actionFocus,
            autoFocus = false,
            wrapUp = false,
            onVerticalMove = { index, down ->
                if (!down && index == 0) {
                    urlFocus.requestFocus()
                    true
                } else {
                    false
                }
            },
        ) { _, focused ->
            FocusableRow(focused = focused, onClick = confirm) {
                Text(
                    text = when {
                        existingPodcastId != null -> stringResource(R.string.addurl_already_subscribed)
                        previewArgs != null -> stringResource(
                            R.string.addurl_preview,
                            previewArgs!!.title ?: previewArgs!!.feedUrl,
                        )
                        else -> stringResource(R.string.addurl_fetch)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        // The field and any status/preview rows are short; without a weighted
        // middle the HintBar is laid out under them and floats above dead space.
        Spacer(modifier = Modifier.weight(1f))
        HintBar(
            modifier = Modifier.testTag("hint-bar"),
            hints = if (fieldFocused) {
                // The IME's OK commits the field through its Go action, and
                // Down remains the raw-key fallback that hands focus to the row.
                listOf(
                    Hint("OK", stringResource(actionLabel), confirm),
                    Hint("Down", stringResource(actionLabel)) {
                        actionFocus.requestFocus()
                    },
                )
            } else {
                emptyList()
            },
        )
    }
}
