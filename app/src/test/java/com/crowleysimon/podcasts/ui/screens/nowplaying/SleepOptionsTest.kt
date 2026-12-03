package com.crowleysimon.podcasts.ui.screens.nowplaying

import com.crowleysimon.podcasts.playback.SleepTimerPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepOptionsTest {
    @Test
    fun `minute, end and off presets are offered without chapters`() {
        assertEquals(
            listOf(
                SleepTimerPreset.FIVE,
                SleepTimerPreset.TEN,
                SleepTimerPreset.FIFTEEN,
                SleepTimerPreset.THIRTY,
                SleepTimerPreset.FORTY_FIVE,
                SleepTimerPreset.SIXTY,
                SleepTimerPreset.END_OF_EPISODE,
                SleepTimerPreset.OFF,
            ),
            sleepOptions(SleepTimerPreset.OFF, hasChapters = false, countdownRunning = false, extendOneLabel = "Extend +1 min", extendFiveLabel = "Extend +5 min")
                .map { it.preset },
        )
    }

    @Test
    fun `chapter presets appear only when chapters exist`() {
        assertEquals(
            listOf(
                SleepTimerPreset.FIVE,
                SleepTimerPreset.TEN,
                SleepTimerPreset.FIFTEEN,
                SleepTimerPreset.THIRTY,
                SleepTimerPreset.FORTY_FIVE,
                SleepTimerPreset.SIXTY,
                SleepTimerPreset.CHAPTER_ONE,
                SleepTimerPreset.CHAPTER_THREE,
                SleepTimerPreset.CHAPTER_FIVE,
                SleepTimerPreset.END_OF_EPISODE,
                SleepTimerPreset.OFF,
            ),
            sleepOptions(SleepTimerPreset.OFF, hasChapters = true, countdownRunning = false, extendOneLabel = "Extend +1 min", extendFiveLabel = "Extend +5 min")
                .map { it.preset },
        )
    }

    @Test
    fun `extend rows appear only with a running countdown`() {
        val running = sleepOptions(SleepTimerPreset.THIRTY, hasChapters = false, countdownRunning = true, extendOneLabel = "Extend +1 min", extendFiveLabel = "Extend +5 min")
        assertEquals(listOf(1, 5), running.mapNotNull { it.extendMinutes })

        val idle = sleepOptions(SleepTimerPreset.OFF, hasChapters = false, countdownRunning = false, extendOneLabel = "Extend +1 min", extendFiveLabel = "Extend +5 min")
        assertTrue(idle.none { it.extendMinutes != null })
    }

    @Test
    fun `the running preset is marked selected`() {
        val options = sleepOptions(SleepTimerPreset.THIRTY, hasChapters = false, countdownRunning = true, extendOneLabel = "Extend +1 min", extendFiveLabel = "Extend +5 min")

        assertEquals(listOf(SleepTimerPreset.THIRTY), options.filter { it.selected }.map { it.preset })
    }

    @Test
    fun `cycling skips chapter presets without chapters`() {
        assertEquals(
            SleepTimerPreset.END_OF_EPISODE,
            nextSleepPreset(SleepTimerPreset.SIXTY, hasChapters = false, direction = 1),
        )
        assertEquals(
            SleepTimerPreset.CHAPTER_ONE,
            nextSleepPreset(SleepTimerPreset.SIXTY, hasChapters = true, direction = 1),
        )
        assertEquals(
            SleepTimerPreset.OFF,
            nextSleepPreset(SleepTimerPreset.END_OF_EPISODE, hasChapters = false, direction = 1),
        )
    }
}
