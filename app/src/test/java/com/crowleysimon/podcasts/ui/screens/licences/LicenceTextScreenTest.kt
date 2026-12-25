package com.crowleysimon.podcasts.ui.screens.licences

import androidx.compose.material3.MaterialTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.LicenceTextScreenRobot

@RunWith(RobolectricTestRunner::class)
class LicenceTextScreenTest {
    @get:Rule
    val robot = LicenceTextScreenRobot()

    @Test
    fun `the full licence text renders`() {
        robot.setContent {
            MaterialTheme {
                LicenceTextScreen(licenceId = "apache-2.0", onClose = {})
            }
        }

        robot.awaitExactText("Version 2.0, January 2004", substring = true, timeoutMillis = 5_000,)
    }

    @Test
    fun `an unknown licence shows a message instead of crashing`() {
        robot.setContent {
            MaterialTheme {
                LicenceTextScreen(licenceId = "not-a-licence", onClose = {})
            }
        }

        robot.awaitExactText("Licence text not available", timeoutMillis = 5_000,)
    }

    @Test
    fun `the hint bar is hidden when the licence is unavailable`() {
        robot.setContent {
            MaterialTheme {
                LicenceTextScreen(licenceId = "not-a-licence", onClose = {})
            }
        }

        robot.awaitExactText("Licence text not available", timeoutMillis = 5_000,)

        robot.assertTagAbsent("hint-bar")
    }
}
