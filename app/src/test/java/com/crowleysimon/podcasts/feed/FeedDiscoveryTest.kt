package com.crowleysimon.podcasts.feed

import com.crowleysimon.podcasts.network.FeedFetcher
import com.crowleysimon.podcasts.network.FetchResult
import com.crowleysimon.podcasts.testing.RecordingLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedDiscoveryTest {
    private class FakeFetcher : FeedFetcher {
        val bodies = mutableMapOf<String, String>()

        override suspend fun fetch(url: String, etag: String?, lastModified: String?): FetchResult {
            val body = bodies[url] ?: return FetchResult(404, null, null, null)
            return FetchResult(200, body, null, null)
        }
    }

    private class FakeParser : FeedParser {
        override suspend fun parse(xml: String): ParsedPodcast {
            if (!xml.contains("<rss")) error("not a feed")
            return ParsedPodcast(
                title = "Parsed $xml",
                author = null,
                descriptionHtml = null,
                imageUrl = null,
                siteUrl = null,
                episodes = emptyList(),
            )
        }
    }

    @Test
    fun `a direct feed url is used as-is`() = runTest {
        val fetcher = FakeFetcher().apply { bodies["https://example.com/feed.xml"] = "<rss/>" }
        val discovery = FeedDiscovery(fetcher, FakeParser())

        val discovered = discovery.discover("https://example.com/feed.xml")!!

        assertEquals("https://example.com/feed.xml", discovered.feedUrl)
        assertEquals("Parsed <rss/>", discovered.parsed.title)
    }

    @Test
    fun `a site url is probed for an alternate feed link`() = runTest {
        val fetcher = FakeFetcher().apply {
            bodies["https://example.com"] =
                """<html><head><link rel="alternate" type="application/rss+xml" href="/feed.xml"/></head></html>"""
            bodies["https://example.com/feed.xml"] = "<rss/>"
        }
        val discovery = FeedDiscovery(fetcher, FakeParser())

        val discovered = discovery.discover("https://example.com")!!

        assertEquals("https://example.com/feed.xml", discovered.feedUrl)
    }

    @Test
    fun `unparseable urls return null`() = runTest {
        val discovery = FeedDiscovery(FakeFetcher(), FakeParser())
        assertNull(discovery.discover("https://example.com/nothing"))
    }

    @Test
    fun `discovery failures are logged with the url and cause`() = runTest {
        val log = RecordingLog()
        val discovery = FeedDiscovery(FakeFetcher(), FakeParser(), log)

        discovery.discover("https://example.com/nothing")

        val text = log.read()
        assertTrue("url missing from:\n$text", text.contains("https://example.com/nothing"))
        assertTrue("cause missing from:\n$text", text.contains("HTTP 404"))
    }

    @Test
    fun `cancellation from the fetcher is rethrown`() {
        val fetcher = object : FeedFetcher {
            override suspend fun fetch(url: String, etag: String?, lastModified: String?): FetchResult {
                throw CancellationException("cancelled")
            }
        }
        val discovery = FeedDiscovery(fetcher, FakeParser())

        assertThrows(CancellationException::class.java) {
            runBlocking { discovery.discover("https://example.com/feed.xml") }
        }
    }
}
