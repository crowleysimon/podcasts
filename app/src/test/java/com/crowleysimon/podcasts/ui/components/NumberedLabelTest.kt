package com.crowleysimon.podcasts.ui.components

import com.crowleysimon.family.ui.components.DpadList
import com.crowleysimon.family.ui.input.numberedLabel

import org.junit.Assert.assertEquals
import org.junit.Test

class NumberedLabelTest {
    @Test
    fun `positions up to nine are prefixed and later positions are not`() {
        assertEquals("1 Play", numberedLabel(0, "Play"))
        assertEquals("9 Search", numberedLabel(8, "Search"))
        assertEquals("Queue", numberedLabel(9, "Queue"))
    }
}

class ChapterLabelTest {
    @Test
    fun `ordinals stop at nine`() {
        assertEquals("1. Intro", chapterLabel(0, "Intro"))
        assertEquals("9. Ninth", chapterLabel(8, "Ninth"))
    }

    @Test
    fun `a tenth chapter drops the ordinal rather than showing 10`() {
        // DpadList only acts on 1-9, so "10." would promise a shortcut that
        // does not exist. The title still identifies the row.
        assertEquals("Tenth", chapterLabel(9, "Tenth"))
        assertEquals("Twelfth", chapterLabel(11, "Twelfth"))
    }
}
