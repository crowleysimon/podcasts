package com.crowleysimon.podcasts

import android.view.KeyEvent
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
import com.crowleysimon.podcasts.testing.robots.SettingsNotificationBannerRobot

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class SettingsNotificationBannerTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val robot = SettingsNotificationBannerRobot()

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var permission: NotificationPermission

    private val banner = "Notifications are off in system settings — OK to open"

    @Before
    fun setUp() {
        hiltRule.inject()
        (permission as FakeNotificationPermission).granted = false
        runBlocking { settings.setNotificationsEnabled(false) }
    }

    @Test
    fun notificationsOffBannerIsReachableAndOpensSystemSettings() {
        openSettings()
        robot.awaitExactText(banner, timeoutMillis = 5_000)

        robot.pressDirectionCenter()

        robot.waitUntil(timeoutMillis = 5_000) {
            robot.nextStartedIntent()?.action ==
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
        }
    }

    @Test
    fun notificationsBannerClearsWhenThePermissionIsGrantedOnResume() {
        openSettings()
        robot.awaitExactText(banner, timeoutMillis = 5_000)

        (permission as FakeNotificationPermission).granted = true
        robot.moveToState(Lifecycle.State.STARTED)
        robot.moveToState(Lifecycle.State.RESUMED)

        robot.awaitAbsentText(banner, timeoutMillis = 5_000)
    }

    private fun openSettings() {
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
        robot.dispatchKey(KeyEvent.KEYCODE_STAR)
        robot.awaitExactText("8 Settings", timeoutMillis = 5_000)
        repeat(7) { robot.pressDirectionDown() }
        robot.pressDirectionCenter()
    }
}
