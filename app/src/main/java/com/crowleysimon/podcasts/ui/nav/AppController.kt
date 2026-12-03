package com.crowleysimon.podcasts.ui.nav

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class HardwareKey { Call, Star, Pound }

data class PendingFeedUrl(
    val requestId: Long,
    val url: String,
)

data class PendingOpmlImport(
    val requestId: Long,
    val uriString: String,
)

class AppController(
    private val navigator: Navigator,
) {
    var hardwareShortcutsEnabled: Boolean = true
    var pendingFeedUrl: PendingFeedUrl? by mutableStateOf(null)
        private set
    var pendingOpmlImport: PendingOpmlImport? by mutableStateOf(null)
        private set

    private var keyOverrideOwner: Any? = null
    private var keyOverride: ((HardwareKey) -> Boolean)? = null
    private var nextIntentRequestId = 0L

    fun handleIncomingIntent(intent: IncomingIntent?) {
        when (intent) {
            null -> Unit
            is IncomingIntent.FeedUrl -> {
                pendingFeedUrl = PendingFeedUrl(nextIntentRequestId++, intent.url)
                if (navigator.current != Screen.AddUrl) {
                    navigator.push(Screen.AddUrl)
                }
            }

            is IncomingIntent.OpmlImport -> {
                pendingOpmlImport = PendingOpmlImport(nextIntentRequestId++, intent.uriString)
                if (navigator.current != Screen.More) {
                    navigator.push(Screen.More)
                }
            }
        }
    }

    fun consumeFeedUrl(requestId: Long) {
        if (pendingFeedUrl?.requestId == requestId) pendingFeedUrl = null
    }

    fun consumeOpmlImport(requestId: Long) {
        if (pendingOpmlImport?.requestId == requestId) pendingOpmlImport = null
    }

    private fun togglePlayer(): Boolean {
        if (navigator.current == Screen.NowPlaying) {
            navigator.pop()
        } else {
            navigator.push(Screen.NowPlaying)
        }
        return true
    }

    fun setKeyOverride(owner: Any, handler: (HardwareKey) -> Boolean) {
        keyOverrideOwner = owner
        keyOverride = handler
    }

    fun clearKeyOverride(owner: Any) {
        if (keyOverrideOwner === owner) {
            keyOverrideOwner = null
            keyOverride = null
        }
    }

    fun handleKey(key: HardwareKey): Boolean {
        if (!hardwareShortcutsEnabled) return false
        if (keyOverride?.invoke(key) == true) return true

        return when (val screen = navigator.current) {
            Screen.Home -> when (key) {
                HardwareKey.Star -> {
                    navigator.push(Screen.More)
                    true
                }

                HardwareKey.Pound -> togglePlayer()

                HardwareKey.Call -> false
            }

            is Screen.Show -> when (key) {
                HardwareKey.Star -> {
                    navigator.push(Screen.ShowMore(screen.podcastId))
                    true
                }

                HardwareKey.Pound -> togglePlayer()

                HardwareKey.Call -> false
            }

            is Screen.Episode -> when (key) {
                HardwareKey.Pound -> togglePlayer()

                else -> false
            }

            Screen.Queue -> when (key) {
                HardwareKey.Star -> {
                    navigator.push(Screen.QueueMore(null))
                    true
                }

                HardwareKey.Pound -> togglePlayer()

                HardwareKey.Call -> false
            }

            Screen.NowPlaying -> when (key) {
                HardwareKey.Pound -> togglePlayer()

                else -> false
            }

            Screen.Downloads -> when (key) {
                HardwareKey.Star -> {
                    navigator.push(Screen.DownloadsMore(null))
                    true
                }

                HardwareKey.Pound -> togglePlayer()

                else -> false
            }

            Screen.More, Screen.Subscriptions, Screen.Search, Screen.Stats, Screen.Settings -> when (key) {
                HardwareKey.Pound -> togglePlayer()

                else -> false
            }

            else -> false
        }
    }
}
