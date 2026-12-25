package com.crowleysimon.podcasts.ui.screens.licences

import androidx.compose.material3.MaterialTheme
import com.crowleysimon.podcasts.testing.robots.RobotKey
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.LicencesScreenRobot

@RunWith(RobolectricTestRunner::class)
class LicencesScreenTest {
    @get:Rule
    val robot = LicencesScreenRobot()

    private fun show(onOpenLicence: (LicenceKind) -> Unit = {}) {
        robot.setContent {
            MaterialTheme {
                LicencesScreen(onOpenLicence = onOpenLicence, onClose = {})
            }
        }
        robot.awaitExactText("Open source licences", timeoutMillis = 5_000)
    }

    @Test
    fun `the licence rows open the full texts`() {
        var opened: LicenceKind? = null
        show { opened = it }

        assertEquals(3, robot.textCount("Full text"))
        robot.pressDirectionCenter()

        assertEquals(LicenceKind.APACHE_2, opened)
    }

    @Test
    fun `libraries are listed with their licence`() {
        show()

        robot.scrollToText("jsoup")
        robot.assertTextDisplayed("jsoup")

        robot.scrollToText("Robolectric")
        robot.assertTextDisplayed("Robolectric")
    }
}
