package com.crowleysimon.podcasts.playback

import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepTimerTest {
    @Test
    fun `minute timer counts down and expires once`() = runTest {
        var expired = 0
        val timer = SleepTimer(
            scope = backgroundScope,
            onMinuteExpired = { expired++ },
            onEndOfEpisodeChanged = {},
        )

        timer.set(SleepTimerPreset.FIFTEEN)
        assertEquals(SleepTimerState.Countdown(900_000, SleepTimerPreset.FIFTEEN), timer.state.value)

        advanceTimeBy(899_000)
        runCurrent()
        assertEquals(SleepTimerState.Countdown(1_000, SleepTimerPreset.FIFTEEN), timer.state.value)

        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(SleepTimerState.Off, timer.state.value)
        assertEquals(1, expired)
    }

    @Test
    fun `countdown carries the chosen preset`() = runTest {
        val timer = SleepTimer(
            scope = backgroundScope,
            onMinuteExpired = {},
            onEndOfEpisodeChanged = {},
        )

        timer.set(SleepTimerPreset.FIFTEEN)

        assertEquals(
            SleepTimerPreset.FIFTEEN,
            (timer.state.value as SleepTimerState.Countdown).preset,
        )
    }

    @Test
    fun `end of episode toggles pause-at-end`() = runTest {
        var pauseAtEnd = false
        val timer = SleepTimer(
            scope = backgroundScope,
            onMinuteExpired = {},
            onEndOfEpisodeChanged = { pauseAtEnd = it },
        )

        timer.set(SleepTimerPreset.END_OF_EPISODE)
        assertTrue(pauseAtEnd)
        assertEquals(SleepTimerState.EndOfEpisode, timer.state.value)

        timer.set(SleepTimerPreset.OFF)
        assertFalse(pauseAtEnd)
        assertEquals(SleepTimerState.Off, timer.state.value)
    }

    @Test
    fun `end of episode timer clears itself when the episode ends`() = runTest {
        var pauseAtEnd = false
        val timer = SleepTimer(
            scope = backgroundScope,
            onMinuteExpired = {},
            onEndOfEpisodeChanged = { pauseAtEnd = it },
        )

        timer.set(SleepTimerPreset.END_OF_EPISODE)
        timer.clearIfAtEnd()

        assertFalse(pauseAtEnd)
        assertEquals(SleepTimerState.Off, timer.state.value)
    }

    @Test
    fun `episode end leaves a running countdown alone`() = runTest {
        var pauseAtEnd = false
        val timer = SleepTimer(
            scope = backgroundScope,
            onMinuteExpired = {},
            onEndOfEpisodeChanged = { pauseAtEnd = it },
        )

        timer.set(SleepTimerPreset.FIVE)
        timer.clearIfAtEnd()

        assertEquals(SleepTimerState.Countdown(300_000, SleepTimerPreset.FIVE), timer.state.value)
        assertFalse(pauseAtEnd)
    }

    @Test
    fun `replacing a running timer cancels the old countdown`() = runTest {
        var expired = 0
        val timer = SleepTimer(
            scope = backgroundScope,
            onMinuteExpired = { expired++ },
            onEndOfEpisodeChanged = {},
        )

        timer.set(SleepTimerPreset.FIVE)
        advanceTimeBy(60_000)
        runCurrent()
        timer.set(SleepTimerPreset.OFF)
        advanceTimeBy(10 * 60_000)
        runCurrent()

        assertEquals(0, expired)
        assertEquals(SleepTimerState.Off, timer.state.value)
    }

    @Test
    fun `chapter presets set a chapter state`() = runTest {
        val timer = SleepTimer(
            scope = backgroundScope,
            onMinuteExpired = {},
            onEndOfEpisodeChanged = {},
        )

        timer.set(SleepTimerPreset.CHAPTER_THREE)

        assertEquals(SleepTimerState.Chapters(SleepTimerPreset.CHAPTER_THREE), timer.state.value)
    }

    @Test
    fun `extend adds minutes to a running countdown`() = runTest {
        var expired = 0
        val timer = SleepTimer(
            scope = backgroundScope,
            onMinuteExpired = { expired++ },
            onEndOfEpisodeChanged = {},
        )

        timer.set(SleepTimerPreset.FIVE)
        advanceTimeBy(60_000)
        runCurrent()
        timer.extend(5)

        assertEquals(SleepTimerState.Countdown(540_000, SleepTimerPreset.FIVE), timer.state.value)

        advanceTimeBy(539_000)
        runCurrent()
        assertEquals(0, expired)

        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, expired)
    }

    @Test
    fun `extend does nothing without a countdown`() = runTest {
        val timer = SleepTimer(
            scope = backgroundScope,
            onMinuteExpired = {},
            onEndOfEpisodeChanged = {},
        )

        timer.set(SleepTimerPreset.CHAPTER_ONE)
        timer.extend(5)

        assertEquals(SleepTimerState.Chapters(SleepTimerPreset.CHAPTER_ONE), timer.state.value)
    }

    @Test
    fun `clearIfAtEnd clears chapter and end of episode states`() = runTest {
        var pauseAtEnd = false
        val timer = SleepTimer(
            scope = backgroundScope,
            onMinuteExpired = {},
            onEndOfEpisodeChanged = { pauseAtEnd = it },
        )

        timer.set(SleepTimerPreset.CHAPTER_ONE)
        timer.clearIfAtEnd()
        assertEquals(SleepTimerState.Off, timer.state.value)

        timer.set(SleepTimerPreset.END_OF_EPISODE)
        timer.clearIfAtEnd()
        assertFalse(pauseAtEnd)
        assertEquals(SleepTimerState.Off, timer.state.value)
    }
}
