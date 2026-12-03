package com.crowleysimon.podcasts.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedUrlTest {
    @Test
    fun `normalises case, fragment and trailing slash`() {
        assertEquals(
            "https://example.com/feed?x=1",
            FeedUrl.normalize("HTTPS://Example.COM/feed/?x=1#frag"),
        )
        assertEquals(
            "https://example.com/feed",
            FeedUrl.normalize("https://example.com/feed/"),
        )
    }

    @Test
    fun `keeps ports and paths`() {
        assertEquals(
            "https://example.com:8443/pod/rss",
            FeedUrl.normalize("https://example.com:8443/pod/rss"),
        )
    }

    @Test
    fun `detects https only`() {
        assertTrue(FeedUrl.isHttps("https://example.com/feed"))
        assertTrue(FeedUrl.isHttps("HTTPS://example.com/feed"))
        assertFalse(FeedUrl.isHttps("http://example.com/feed"))
        assertFalse(FeedUrl.isHttps("ftp://example.com/feed"))
    }

    @Test
    fun `upgrades an insecure url to https`() {
        assertEquals("https://example.com/feed", FeedUrl.httpsUpgrade("http://example.com/feed"))
        assertEquals("https://example.com/feed", FeedUrl.httpsUpgrade("HTTP://example.com/feed"))
        assertEquals("https://example.com/feed", FeedUrl.httpsUpgrade("https://example.com/feed"))
    }

    @Test
    fun `leaves a non-http url unchanged when upgrading`() {
        assertEquals("ftp://example.com/feed", FeedUrl.httpsUpgrade("ftp://example.com/feed"))
        assertEquals("example.com/feed", FeedUrl.httpsUpgrade("example.com/feed"))
    }
}
