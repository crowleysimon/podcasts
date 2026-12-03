package com.crowleysimon.podcasts.ui.screens.preview

import com.crowleysimon.podcasts.feed.ParsedPodcast
import com.crowleysimon.podcasts.ui.nav.PreviewArgs
import org.junit.Assert.assertEquals
import org.junit.Test

class PreviewScreenTest {
    private fun parsed(siteUrl: String?) = ParsedPodcast(
        title = "Show",
        author = null,
        descriptionHtml = null,
        imageUrl = null,
        siteUrl = siteUrl,
        episodes = emptyList(),
    )

    @Test
    fun `website url prefers the stored site url`() {
        val args = PreviewArgs(
            feedUrl = "https://example.com/feed",
            parsed = parsed(siteUrl = "https://parsed.example"),
        )

        assertEquals("https://stored.example", websiteUrl("https://stored.example", args))
    }

    @Test
    fun `website url falls back to the parsed site url`() {
        val args = PreviewArgs(
            feedUrl = "https://example.com/feed",
            parsed = parsed(siteUrl = "https://example.com"),
        )

        assertEquals("https://example.com", websiteUrl(null, args))
    }

    @Test
    fun `website url falls back to the feed url`() {
        val args = PreviewArgs(feedUrl = "https://example.com/feed", parsed = parsed(siteUrl = null))

        assertEquals("https://example.com/feed", websiteUrl(null, args))
    }

    @Test
    fun `website url falls back to the feed url without a parsed feed`() {
        val args = PreviewArgs(feedUrl = "https://example.com/feed")

        assertEquals("https://example.com/feed", websiteUrl(null, args))
    }
}
