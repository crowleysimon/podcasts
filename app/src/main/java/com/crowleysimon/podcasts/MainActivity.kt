package com.crowleysimon.podcasts

import android.app.UiModeManager
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.crowleysimon.family.ui.components.FamilyHintBarStyle
import com.crowleysimon.family.ui.components.LocalFamilyHintBarStyle
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.settings.HintBarStyle
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.settings.ThemeMode
import com.crowleysimon.podcasts.settings.toFamily
import com.crowleysimon.podcasts.ui.PodcastsRoot
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.HardwareKey
import com.crowleysimon.podcasts.ui.nav.IncomingIntentParser
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.theme.PodcastsTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val navigator = Navigator()
    private val controller = AppController(navigator)

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var playback: PlaybackCoordinator

    @Inject
    lateinit var playbackConnection: PlaybackConnection

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        navigator.restoreState(savedInstanceState)
        if (savedInstanceState == null) {
            handleIncomingIntent(intent)
        }
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val themeMode by settings.themeMode
                .collectAsStateWithLifecycle(initialValue = ThemeMode.SYSTEM)
            // No default: starting from DEFAULT would paint the full bar for
            // one frame when the persisted value is OFF.
            val hintBarStyle by settings.hintBarStyle
                .collectAsStateWithLifecycle(initialValue = null)
            val darkTheme = isSystemInDarkTheme()
            LaunchedEffect(themeMode) {
                context.getSystemService(UiModeManager::class.java)
                    .setApplicationNightMode(themeMode.toUiNightMode())
            }
            LaunchedEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                        )
                    },
                    navigationBarStyle = if (darkTheme) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT,
                        )
                    },
                )
            }
            CompositionLocalProvider(
                LocalFamilyHintBarStyle provides (hintBarStyle?.toFamily() ?: FamilyHintBarStyle.OFF),
            ) {
                PodcastsTheme(darkTheme = darkTheme) {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        PodcastsRoot(navigator = navigator, controller = controller)
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // A normal UI launch does not need a service; reconnect after recreation only
        // when this process's UI already requested playback from the shared connection.
        if (playbackConnection.hasPlaybackDemand) playbackConnection.connect()
    }

    override fun onStop() {
        // Releasing a MediaController does not stop its service/player, so background
        // playback continues while this UI is gone.
        playbackConnection.release()
        super.onStop()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_CALL) {
            if (event.repeatCount == 0 &&
                controller.hardwareShortcutsEnabled &&
                !controller.handleKey(HardwareKey.Call)) {
                lifecycleScope.launch { playback.onCallPressed() }
            }
            return true
        }
        if (event.repeatCount == 0 && controller.hardwareShortcutsEnabled) {
            when (keyCode) {
                KeyEvent.KEYCODE_STAR -> {
                    controller.handleKey(HardwareKey.Star)
                    return true
                }

                KeyEvent.KEYCODE_POUND -> {
                    controller.handleKey(HardwareKey.Pound)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        navigator.saveState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    internal fun handleIncomingIntent(intent: Intent?) {
        controller.handleIncomingIntent(IncomingIntentParser.parse(intent))
    }
}
