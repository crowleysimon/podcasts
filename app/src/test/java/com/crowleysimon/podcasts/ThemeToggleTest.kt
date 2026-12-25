package com.crowleysimon.podcasts

import android.app.UiModeManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.settings.SettingsStore
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import com.crowleysimon.podcasts.testing.robots.ThemeToggleRobot

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class ThemeToggleTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val robot = ThemeToggleRobot()

    @Inject
    lateinit var settings: SettingsStore

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    private fun themeLabel(): String {
        return robot.themeLabel()
    }

    @Test
    fun themeSettingCycles() {
        robot.awaitExactText("More", timeoutMillis = 5_000)
        robot.clickText("More")
        robot.clickText("8 Settings")

        val beforeMode = runBlocking { settings.themeMode.first() }
        val before = themeLabel()
        robot.clickText(before)
        robot.waitUntil(timeoutMillis = 5_000) { themeLabel() != before }

        // A label change alone proves nothing: the row could relabel without the
        // setting being persisted or applied. Assert both the store and the
        // platform mode the activity pushes from it.
        val afterMode = runBlocking { settings.themeMode.first() }
        assertEquals("the settings store must record the cycled mode", beforeMode.next(), afterMode)
        assertEquals(
            "the activity must apply the stored mode to the platform",
            afterMode.toUiNightMode(),
            ApplicationProvider.getApplicationContext<Context>()
                .getSystemService(UiModeManager::class.java)
                .let { shadowOf(it).applicationNightMode },
        )
    }
}
