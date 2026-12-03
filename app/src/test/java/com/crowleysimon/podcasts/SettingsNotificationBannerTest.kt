package com.crowleysimon.podcasts

import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.Lifecycle
import com.crowleysimon.podcasts.notifications.NotificationPermission
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.FakeNotificationPermission
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.nextStartedIntent
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class SettingsNotificationBannerTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var permission: NotificationPermission

    private val banner = hasText("Notifications are off in system settings — OK to open")

    @Before
    fun setUp() {
        hiltRule.inject()
        (permission as FakeNotificationPermission).granted = false
        runBlocking { settings.setNotificationsEnabled(false) }
    }

    @Test
    fun notificationsOffBannerIsReachableAndOpensSystemSettings() {
        openSettings()
        composeRule.waitUntilExactlyOneExists(banner, timeoutMillis = 5_000)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.activity.nextStartedIntent()?.action ==
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
        }
    }

    @Test
    fun notificationsBannerClearsWhenThePermissionIsGrantedOnResume() {
        openSettings()
        composeRule.waitUntilExactlyOneExists(banner, timeoutMillis = 5_000)

        (permission as FakeNotificationPermission).granted = true
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        composeRule.waitUntilDoesNotExist(banner, timeoutMillis = 5_000)
    }

    private fun openSettings() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }
        composeRule.waitUntilExactlyOneExists(hasText("8 Settings"), timeoutMillis = 5_000)
        repeat(7) { composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) } }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    }
}
