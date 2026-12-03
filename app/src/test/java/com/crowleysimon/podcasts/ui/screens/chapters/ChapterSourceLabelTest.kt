package com.crowleysimon.podcasts.ui.screens.chapters

import com.crowleysimon.podcasts.feed.ChapterRefresher
import com.crowleysimon.podcasts.R
import org.junit.Assert.assertEquals
import org.junit.Test
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

class ChapterSourceLabelTest {
    @Test
    fun `podcasting 2 0 source reads as the spec label`() {
        assertEquals("Podcasting 2.0", chapterSourceLabel(ChapterRefresher.CHAPTER_SOURCE, "Podcasting 2.0", "ID3"))
    }

    @Test
    fun `id3 source keeps its spec casing`() {
        assertEquals("ID3", chapterSourceLabel("ID3", "Podcasting 2.0", "ID3"))
    }

    @Test
    fun `missing source is blank`() {
        assertEquals("", chapterSourceLabel(null, "Podcasting 2.0", "ID3"))
    }
}
