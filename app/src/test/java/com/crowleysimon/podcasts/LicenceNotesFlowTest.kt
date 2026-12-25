package com.crowleysimon.podcasts

import android.view.KeyEvent
import com.crowleysimon.podcasts.testing.robots.RobotKey
import com.crowleysimon.podcasts.testing.dispatchKey
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.crowleysimon.podcasts.testing.robots.LicenceNotesFlowRobot

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class LicenceNotesFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val robot = LicenceNotesFlowRobot()

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun `settings opens the licence notes and the full text`() {
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)

        robot.dispatchKey(KeyEvent.KEYCODE_STAR)
        robot.awaitExactText("8 Settings", timeoutMillis = 5_000)
        robot.runOnActivity { dispatchKey(KeyEvent.KEYCODE_8) }
        robot.awaitExactText("Theme:", substring = true, timeoutMillis = 5_000)

        // Wrap up to Version, then Licences; OK opens the list.
        repeat(2) { robot.pressDirectionUp() }
        robot.pressDirectionCenter()
        robot.awaitExactText("libraries", substring = true, timeoutMillis = 5_000)

        // The first row is the Apache licence; OK opens the full text.
        robot.pressDirectionCenter()
        robot.awaitExactText("TERMS AND CONDITIONS", substring = true, timeoutMillis = 5_000,)
    }
}
