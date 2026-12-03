package com.crowleysimon.podcasts.ui.screens.chapters

import org.junit.Assert.assertEquals
import org.junit.Test

class ChapterProgressTest {
    @Test
    fun `progress is zero without an end bound`() {
        assertEquals(0f, chapterProgress(positionMs = 5_000, startMs = 1_000, endMs = null), 0.001f)
    }

    @Test
    fun `progress is proportional within the chapter`() {
        assertEquals(0.5f, chapterProgress(positionMs = 15_000, startMs = 10_000, endMs = 20_000), 0.001f)
    }

    @Test
    fun `progress clamps before the chapter start`() {
        assertEquals(0f, chapterProgress(positionMs = 5_000, startMs = 10_000, endMs = 20_000), 0.001f)
    }

    @Test
    fun `progress clamps after the chapter end`() {
        assertEquals(1f, chapterProgress(positionMs = 25_000, startMs = 10_000, endMs = 20_000), 0.001f)
    }

    @Test
    fun `a zero length chapter has no progress`() {
        assertEquals(0f, chapterProgress(positionMs = 10_000, startMs = 10_000, endMs = 10_000), 0.001f)
    }
}
