package com.crowleysimon.podcasts.ui

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.core.graphics.Insets
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.MainActivity
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.Screen
import com.crowleysimon.podcasts.ui.theme.PodcastsTheme
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import com.crowleysimon.podcasts.testing.robots.HintBarEdgeToEdgeRobot

/**
 * Edge-to-edge defect: the hint bar's rounded background stopped at the
 * navigation-bar inset, so the screen background showed through the strip
 * below it. The root now leaves the bottom inset to the hint bar, whose
 * background owns it, so its colour reaches the bottom of the screen.
 *
 * Falsified by padding the root's bottom again (or dropping the bar's inset
 * padding): the bottom row then renders the screen background and the colour
 * comparison fails.
 *
 * Hosts [PodcastsRoot] on [Screen.Subscriptions] (which carries non-empty
 * non-obvious hints `# · Player` and `* · More`) inside a Hilt-backed
 * [MainActivity] so the real root and ViewModel render with injected
 * navigation-bar insets.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HintBarEdgeToEdgeTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val robot = HintBarEdgeToEdgeRobot()

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    private fun context(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun theHintBarBackgroundReachesTheBottomOfTheScreen() {
        val navBarPx = 96
        val navigator = Navigator().apply { push(Screen.Subscriptions) }
        val controller = AppController(navigator)

        robot.setContentWithNavigationBarPixels(navBarPx) {
            PodcastsTheme(darkTheme = false) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    PodcastsRoot(navigator = navigator, controller = controller)
                }
            }
        }
        robot.awaitAnyText(context().getString(R.string.hint_more), timeoutMillis = 5_000,)

        robot.assertBackgroundReachesBottom(navBarPx)
    }
}
