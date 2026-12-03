package com.crowleysimon.podcasts.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PodcastDurationParserTest {
    @Test
    fun `parses hours, minutes and seconds`() {
        assertEquals(3723L, PodcastDurationParser.parse("01:02:03"))
        assertEquals(754L, PodcastDurationParser.parse("12:34"))
        assertEquals(90L, PodcastDurationParser.parse("90"))
        assertEquals(3723L, PodcastDurationParser.parse("1:02:03.5"))
    }

    @Test
    fun `rejects blanks and garbage`() {
        assertNull(PodcastDurationParser.parse(null))
        assertNull(PodcastDurationParser.parse(""))
        assertNull(PodcastDurationParser.parse("not a duration"))
        assertNull(PodcastDurationParser.parse("1:2:3:4"))
    }

    @Test
    fun `negative durations are rejected`() {
        assertNull(PodcastDurationParser.parse("-1"))
        assertNull(PodcastDurationParser.parse("-00:30"))
        assertNull(PodcastDurationParser.parse("0:-30"))
        assertNull(PodcastDurationParser.parse("-1:00:00"))
    }

    @Test
    fun `zero is a valid duration`() {
        assertEquals(0L, PodcastDurationParser.parse("0"))
        assertEquals(0L, PodcastDurationParser.parse("00:00"))
    }
}
