package com.crowleysimon.podcasts.ui.nav

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IncomingIntentParserTest {
    @Test
    fun `normalizes podcast schemes to https`() {
        assertEquals(
            "https://example.com/feed.xml",
            IncomingIntentParser.normalizePodcastUrl("itpc://example.com/feed.xml"),
        )
        assertEquals(
            "https://example.com/feed.xml",
            IncomingIntentParser.normalizePodcastUrl("pcast://example.com/feed.xml"),
        )
        assertEquals(
            "https://example.com/feed.xml",
            IncomingIntentParser.normalizePodcastUrl("podcast://example.com/feed.xml"),
        )
        assertEquals(
            "https://example.com/feed.xml",
            IncomingIntentParser.normalizePodcastUrl("podcasts://example.com/feed.xml"),
        )
        assertEquals(
            "https://example.com/feed.xml",
            IncomingIntentParser.normalizePodcastUrl("feed://example.com/feed.xml"),
        )
        assertEquals(
            "https://example.com/Feed.xml?format=rss",
            IncomingIntentParser.normalizePodcastUrl("  ITPC://example.com/Feed.xml?format=rss  "),
        )
    }

    @Test
    fun `preserves explicit http or https when prefixed by a podcast scheme`() {
        assertEquals(
            "http://example.com/feed.xml",
            IncomingIntentParser.normalizePodcastUrl("feed:http://example.com/feed.xml"),
        )
        assertEquals(
            "https://example.com/feed.xml",
            IncomingIntentParser.normalizePodcastUrl("pcast:https://example.com/feed.xml"),
        )
        assertEquals(
            "https://example.com/feed.xml",
            IncomingIntentParser.normalizePodcastUrl("itpc:https://example.com/feed.xml"),
        )
        assertEquals(
            "http://example.com/feed.xml",
            IncomingIntentParser.normalizePodcastUrl("podcasts:http://example.com/feed.xml"),
        )
        assertEquals(
            "https://example.com/feed.xml",
            IncomingIntentParser.normalizePodcastUrl("feed://https://example.com/feed.xml"),
        )
    }

    @Test
    fun `rejects invalid or unsupported urls`() {
        assertNull(IncomingIntentParser.normalizePodcastUrl(null))
        assertNull(IncomingIntentParser.normalizePodcastUrl(""))
        assertNull(IncomingIntentParser.normalizePodcastUrl("   "))
        assertNull(IncomingIntentParser.normalizePodcastUrl("itpc://"))
        assertNull(IncomingIntentParser.normalizePodcastUrl("feed:"))
        assertNull(IncomingIntentParser.normalizePodcastUrl("javascript:alert(1)"))
        assertNull(IncomingIntentParser.normalizePodcastUrl("feed:javascript:alert(1)"))
        assertNull(IncomingIntentParser.normalizePodcastUrl("mailto:test@example.com"))
    }

    @Test
    fun `parses ACTION_SEND plain text urls and prose`() {
        assertEquals(
            IncomingIntent.FeedUrl("https://example.com/feed.xml"),
            IncomingIntentParser.parse(
                action = Intent.ACTION_SEND,
                mimeType = "text/plain",
                dataString = null,
                extraText = "https://example.com/feed.xml",
            ),
        )
        assertEquals(
            IncomingIntent.FeedUrl("https://example.com/feed.xml"),
            IncomingIntentParser.parse(
                action = Intent.ACTION_SEND,
                mimeType = "text/plain; charset=utf-8",
                dataString = null,
                extraText = "Great podcast: https://example.com/feed.xml.",
            ),
        )
        assertEquals(
            IncomingIntent.FeedUrl("https://example.com/show.xml"),
            IncomingIntentParser.parse(
                action = Intent.ACTION_SEND,
                mimeType = "text/plain",
                dataString = null,
                extraText = "Subscribe via itpc://example.com/show.xml!",
            ),
        )
        assertEquals(
            IncomingIntent.FeedUrl("http://example.com/feed.xml"),
            IncomingIntentParser.parse(
                action = Intent.ACTION_SEND,
                mimeType = "text/plain",
                dataString = null,
                extraText = "http://example.com/feed.xml",
            ),
        )
    }

    @Test
    fun `parses ACTION_VIEW for all podcast schemes`() {
        listOf(
            "itpc://example.com/a.xml" to "https://example.com/a.xml",
            "pcast://example.com/b.xml" to "https://example.com/b.xml",
            "podcast://example.com/c.xml" to "https://example.com/c.xml",
            "podcasts://example.com/d.xml" to "https://example.com/d.xml",
            "feed://example.com/e.xml" to "https://example.com/e.xml",
            "feed:http://example.com/f.xml" to "http://example.com/f.xml",
            "pcast:https://example.com/g.xml" to "https://example.com/g.xml",
        ).forEach { (raw, expected) ->
            assertEquals(
                IncomingIntent.FeedUrl(expected),
                IncomingIntentParser.parse(
                    action = Intent.ACTION_VIEW,
                    mimeType = null,
                    dataString = raw,
                    extraText = null,
                ),
            )
        }
    }

    @Test
    fun `parses ACTION_VIEW for OPML uris by mime type or extension`() {
        assertEquals(
            IncomingIntent.OpmlImport("content://com.android.providers.downloads.documents/document/42"),
            IncomingIntentParser.parse(
                action = Intent.ACTION_VIEW,
                mimeType = "text/x-opml",
                dataString = "content://com.android.providers.downloads.documents/document/42",
                extraText = null,
            ),
        )
        assertEquals(
            IncomingIntent.OpmlImport("content://com.android.providers.downloads.documents/document/43"),
            IncomingIntentParser.parse(
                action = Intent.ACTION_VIEW,
                mimeType = "text/x-opml+xml; charset=utf-8",
                dataString = "content://com.android.providers.downloads.documents/document/43",
                extraText = null,
            ),
        )
        assertEquals(
            IncomingIntent.OpmlImport("file:///storage/emulated/0/Download/podcasts.opml"),
            IncomingIntentParser.parse(
                action = Intent.ACTION_VIEW,
                mimeType = null,
                dataString = "file:///storage/emulated/0/Download/podcasts.opml",
                extraText = null,
            ),
        )
        assertEquals(
            IncomingIntent.OpmlImport("content://com.example.files/exports/Backup.OPML?version=1"),
            IncomingIntentParser.parse(
                action = Intent.ACTION_VIEW,
                mimeType = "application/octet-stream",
                dataString = "content://com.example.files/exports/Backup.OPML?version=1",
                extraText = null,
            ),
        )
    }

    @Test
    fun `ignores invalid or unrelated intents`() {
        assertNull(IncomingIntentParser.parse(null))
        assertNull(
            IncomingIntentParser.parse(
                action = Intent.ACTION_MAIN,
                mimeType = null,
                dataString = null,
                extraText = null,
            ),
        )
        assertNull(
            IncomingIntentParser.parse(
                action = Intent.ACTION_SEND,
                mimeType = "image/png",
                dataString = null,
                extraText = "https://example.com/feed.xml",
            ),
        )
        assertNull(
            IncomingIntentParser.parse(
                action = Intent.ACTION_SEND,
                mimeType = "text/plain",
                dataString = null,
                extraText = "no link here",
            ),
        )
        assertNull(
            IncomingIntentParser.parse(
                action = Intent.ACTION_VIEW,
                mimeType = "text/xml",
                dataString = "content://com.example.files/document.xml",
                extraText = null,
            ),
        )
        assertNull(
            IncomingIntentParser.parse(
                action = Intent.ACTION_VIEW,
                mimeType = "application/xml",
                dataString = "file:///storage/emulated/0/document.xml",
                extraText = null,
            ),
        )
        assertNull(
            IncomingIntentParser.parse(
                action = Intent.ACTION_VIEW,
                mimeType = "text/x-opml",
                dataString = "https://example.com/subscriptions.opml",
                extraText = null,
            ),
        )
        assertNull(
            IncomingIntentParser.parse(
                action = Intent.ACTION_VIEW,
                mimeType = null,
                dataString = "https://example.com/show",
                extraText = null,
            ),
        )
        assertNull(
            IncomingIntentParser.parse(
                action = Intent.ACTION_VIEW,
                mimeType = null,
                dataString = "itpc://",
                extraText = null,
            ),
        )
    }
}
