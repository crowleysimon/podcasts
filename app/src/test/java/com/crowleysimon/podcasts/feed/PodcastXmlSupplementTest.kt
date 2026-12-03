package com.crowleysimon.podcasts.feed

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PodcastXmlSupplementTest {
    private val byGuid = """
        <?xml version="1.0"?>
        <rss version="2.0" xmlns:podcast="https://podcastindex.org/namespace/1.0">
          <channel>
            <item>
              <title>One</title>
              <guid>ep-1</guid>
              <podcast:chapters url="https://example.com/1.json" type="application/json+chapters"/>
              <podcast:season>2</podcast:season>
              <podcast:episode>7</podcast:episode>
            </item>
            <item>
              <title>Two</title>
              <guid>ep-2</guid>
            </item>
          </channel>
        </rss>
    """.trimIndent()

    @Test
    fun `matches chapters and season by guid`() {
        val data = PodcastXmlSupplement.parse(byGuid)

        assertEquals("https://example.com/1.json", data.forItem(0, "ep-1").chaptersUrl)
        assertEquals(2, data.forItem(0, "ep-1").season)
        assertEquals(7, data.forItem(0, "ep-1").episode)
        assertNull(data.forItem(1, "ep-2").chaptersUrl)
    }

    @Test
    fun `an unmatched guid does not fall back to document order`() {
        val data = PodcastXmlSupplement.parse(byGuid)

        val unmatched = data.forItem(0, "ep-missing", "https://example.com/1.mp3")

        assertNull(unmatched.chaptersUrl)
        assertNull(unmatched.season)
        assertNull(unmatched.episode)
    }

    @Test
    fun `guid-less items match by enclosure url instead of document order`() {
        val byUrl = """
            <?xml version="1.0"?>
            <rss version="2.0"
                xmlns:podcast="https://podcastindex.org/namespace/1.0"
                xmlns:media="http://search.yahoo.com/mrss/">
              <channel>
                <item>
                  <title>One</title>
                  <enclosure url="https://example.com/1.mp3" type="audio/mpeg"/>
                  <podcast:chapters url="https://example.com/1.json"/>
                  <podcast:season>1</podcast:season>
                </item>
                <item>
                  <title>Two</title>
                  <media:content url="https://example.com/2.mp3" type="audio/mpeg"/>
                  <podcast:chapters url="https://example.com/2.json"/>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val data = PodcastXmlSupplement.parse(byUrl)

        val first = data.forItem(1, null, "https://example.com/1.mp3")
        assertEquals("https://example.com/1.json", first.chaptersUrl)
        assertEquals(1, first.season)
        assertEquals("https://example.com/2.json", data.forItem(0, null, "https://example.com/2.mp3").chaptersUrl)
        assertNull(data.forItem(0, null, "https://example.com/unknown.mp3").chaptersUrl)
    }

    @Test
    fun `media content before an audio enclosure matches under both urls`() {
        val mixed = """
            <?xml version="1.0"?>
            <rss version="2.0"
                xmlns:podcast="https://podcastindex.org/namespace/1.0"
                xmlns:media="http://search.yahoo.com/mrss/">
              <channel>
                <item>
                  <title>One</title>
                  <media:content url="https://example.com/1.mp3" type="audio/mpeg"/>
                  <enclosure url="https://example.com/1-fallback.mp3" type="audio/mpeg"/>
                  <podcast:chapters url="https://example.com/1.json"/>
                  <podcast:season>3</podcast:season>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val data = PodcastXmlSupplement.parse(mixed)

        val media = data.forItem(0, null, "https://example.com/1.mp3")
        assertEquals("https://example.com/1.json", media.chaptersUrl)
        assertEquals(3, media.season)
        val enclosure = data.forItem(0, null, "https://example.com/1-fallback.mp3")
        assertEquals("https://example.com/1.json", enclosure.chaptersUrl)
        assertEquals(3, enclosure.season)
    }

    @Test
    fun `an untyped enclosure does not hide the media content match`() {
        val untyped = """
            <?xml version="1.0"?>
            <rss version="2.0"
                xmlns:podcast="https://podcastindex.org/namespace/1.0"
                xmlns:media="http://search.yahoo.com/mrss/">
              <channel>
                <item>
                  <title>One</title>
                  <enclosure url="https://example.com/1-fallback.mp3"/>
                  <media:content url="https://example.com/1.mp3" type="audio/mpeg"/>
                  <podcast:chapters url="https://example.com/1.json"/>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val data = PodcastXmlSupplement.parse(untyped)

        assertEquals("https://example.com/1.json", data.forItem(0, null, "https://example.com/1.mp3").chaptersUrl)
        assertEquals(
            "https://example.com/1.json",
            data.forItem(0, null, "https://example.com/1-fallback.mp3").chaptersUrl,
        )
    }

    @Test
    fun `an unmatched guid still matches a stable enclosure url`() {
        val withEnclosure = """
            <?xml version="1.0"?>
            <rss version="2.0" xmlns:podcast="https://podcastindex.org/namespace/1.0">
              <channel>
                <item>
                  <title>One</title>
                  <guid>ep-1</guid>
                  <enclosure url="https://example.com/1.mp3" type="audio/mpeg"/>
                  <podcast:chapters url="https://example.com/1.json"/>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val data = PodcastXmlSupplement.parse(withEnclosure)

        assertEquals(
            "https://example.com/1.json",
            data.forItem(0, "ep-renamed", "https://example.com/1.mp3").chaptersUrl,
        )
    }

    @Test
    fun `falls back to document order only when there is no stable identity`() {
        val byOrder = """
            <?xml version="1.0"?>
            <rss version="2.0" xmlns:podcast="https://podcastindex.org/namespace/1.0">
              <channel>
                <item><title>One</title><podcast:chapters url="https://example.com/1.json"/></item>
                <item><title>Two</title></item>
              </channel>
            </rss>
        """.trimIndent()

        val data = PodcastXmlSupplement.parse(byOrder)
        assertEquals("https://example.com/1.json", data.forItem(0, null).chaptersUrl)
        assertNull(data.forItem(1, null).chaptersUrl)
    }

    @Test
    fun `malformed xml yields empty data`() {
        val data = PodcastXmlSupplement.parse("<rss><channel>")
        assertNull(data.forItem(0, "ep-1").chaptersUrl)
    }
}
