package com.crowleysimon.podcasts

import androidx.compose.ui.test.hasText
import androidx.lifecycle.Lifecycle
import com.crowleysimon.podcasts.notifications.NotificationPermission
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.FakeNotificationPermission
import com.crowleysimon.podcasts.testing.nextStartedIntent
import com.crowleysimon.podcasts.testing.robots.PodcastsAppRobot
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
    val app = PodcastsAppRobot()

    private val composeRule get() = app.composeRule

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

        app.dpadCenter()

        app.await {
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
        app.home.awaitLoaded()
        app.openMore()
        repeat(7) { app.dpadDown() }
        app.dpadCenter()
    }
}
