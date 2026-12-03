package com.crowleysimon.podcasts.ui.screens.nowplaying

import com.crowleysimon.podcasts.playback.SleepTimerPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SpeedOptionsTest {
    @Test
    fun `speed options list every preset and a reset entry when an override is active`() {
        val options = speedOptions(overrideActive = true, resetLabel = "Reset to default")

        assertEquals(
            listOf(0.90f, 0.95f, 1.00f, 1.05f, 1.10f, 1.15f, 1.20f, 1.25f, 1.50f, 1.75f, 2.00f),
            options.mapNotNull { it.speed },
        )
        assertEquals("Reset to default", options.last().label)
        assertNull(options.last().speed)
    }

    @Test
    fun `speed options omit the reset entry without an override`() {
        val options = speedOptions(overrideActive = false, resetLabel = "Reset to default")

        assertEquals(
            listOf(0.90f, 0.95f, 1.00f, 1.05f, 1.10f, 1.15f, 1.20f, 1.25f, 1.50f, 1.75f, 2.00f),
            options.map { it.speed },
        )
    }

    @Test
    fun `sleep presets cycle from the running preset`() {
        assertEquals(SleepTimerPreset.THIRTY, nextSleepPreset(SleepTimerPreset.FIFTEEN, hasChapters = false, direction = 1))
        assertEquals(SleepTimerPreset.TEN, nextSleepPreset(SleepTimerPreset.FIFTEEN, hasChapters = false, direction = -1))
        assertEquals(SleepTimerPreset.FIVE, nextSleepPreset(SleepTimerPreset.OFF, hasChapters = false, direction = 1))
        assertEquals(SleepTimerPreset.OFF, nextSleepPreset(SleepTimerPreset.END_OF_EPISODE, hasChapters = false, direction = 1))
    }
}
