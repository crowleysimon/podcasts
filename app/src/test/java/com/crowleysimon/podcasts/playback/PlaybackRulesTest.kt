package com.crowleysimon.podcasts.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRulesTest {
    @Test
    fun `resume keeps mid-episode positions`() {
        assertEquals(120_000L, PlaybackRules.resumePositionMs(120_000, 1_800_000))
    }

    @Test
    fun `resume restarts within five seconds of either end`() {
        assertEquals(0L, PlaybackRules.resumePositionMs(4_999, 1_800_000))
        assertEquals(0L, PlaybackRules.resumePositionMs(1_795_001, 1_800_000))
        assertEquals(0L, PlaybackRules.resumePositionMs(10_000, 0))
    }

    @Test
    fun `played threshold is thirty seconds from the end`() {
        assertTrue(PlaybackRules.shouldMarkPlayed(1_770_000, 1_800_000))
        assertFalse(PlaybackRules.shouldMarkPlayed(1_769_999, 1_800_000))
        assertFalse(PlaybackRules.shouldMarkPlayed(500_000, 0))
    }

    @Test
    fun `intro skip jumps to the intro end only when inside it`() {
        assertEquals(30_000L, PlaybackRules.skipIntroTargetMs(10_000, 30_000))
        assertEquals(10_000L, PlaybackRules.skipIntroTargetMs(10_000, 0))
        assertEquals(40_000L, PlaybackRules.skipIntroTargetMs(40_000, 30_000))
        assertEquals(0L, PlaybackRules.skipIntroTargetMs(0, 0))
    }

    @Test
    fun `outro skip needs a known duration and a configured skip`() {
        assertTrue(PlaybackRules.shouldSkipOutro(1_740_000, 1_800_000, 60_000))
        assertFalse(PlaybackRules.shouldSkipOutro(1_739_999, 1_800_000, 60_000))
        assertFalse(PlaybackRules.shouldSkipOutro(1_770_000, 1_800_000, 0))
        assertFalse(PlaybackRules.shouldSkipOutro(1_770_000, 0, 60_000))
    }

    @Test
    fun `outro pauses only for end of episode or chapter timers without a target`() {
        assertTrue(PlaybackRules.pausesAtOutro(SleepTimerState.EndOfEpisode, null))
        assertTrue(PlaybackRules.pausesAtOutro(SleepTimerState.Chapters(SleepTimerPreset.CHAPTER_ONE), null))
        assertFalse(PlaybackRules.pausesAtOutro(SleepTimerState.Chapters(SleepTimerPreset.CHAPTER_ONE), 5_000L))
        assertFalse(PlaybackRules.pausesAtOutro(null, null))
    }

    @Test
    fun `chapter sleep targets the next boundaries ahead`() {
        val starts = listOf(0L, 60_000L, 120_000L, 180_000L)
        assertEquals(60_000L, PlaybackRules.chapterSleepTargetMs(10_000, starts, 1))
        assertEquals(180_000L, PlaybackRules.chapterSleepTargetMs(10_000, starts, 3))
        assertNull(PlaybackRules.chapterSleepTargetMs(130_000, starts, 3))
        assertNull(PlaybackRules.chapterSleepTargetMs(10_000, emptyList(), 1))
        assertNull(PlaybackRules.chapterSleepTargetMs(10_000, starts, 0))
    }
}
