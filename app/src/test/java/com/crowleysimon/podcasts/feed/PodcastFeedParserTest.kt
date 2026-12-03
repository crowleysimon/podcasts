package com.crowleysimon.podcasts.feed

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PodcastFeedParserTest {
    private val parser = PodcastFeedParser()

    private val rss = """
        <?xml version="1.0"?>
        <rss version="2.0"
            xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd"
            xmlns:podcast="https://podcastindex.org/namespace/1.0"
            xmlns:media="http://search.yahoo.com/mrss/">
          <channel>
            <title>Example Podcast</title>
            <link>https://example.com</link>
            <description>Channel description</description>
            <itunes:author>Channel Author</itunes:author>
            <itunes:image href="https://example.com/cover.jpg"/>
            <item>
              <title>First episode</title>
              <guid>ep-1</guid>
              <pubDate>Thu, 10 Sep 2026 10:00:00 GMT</pubDate>
              <description><![CDATA[<p>First body</p>]]></description>
              <enclosure url="https://example.com/1.mp3" length="12345" type="audio/mpeg"/>
              <itunes:duration>01:02:03</itunes:duration>
              <itunes:season>2</itunes:season>
              <itunes:episode>7</itunes:episode>
              <podcast:chapters url="https://example.com/1.chapters.json" type="application/json+chapters"/>
            </item>
            <item>
              <title>Second episode</title>
              <guid>ep-2</guid>
              <media:content url="https://example.com/2.mp3" type="audio/mpeg"/>
              <itunes:duration>12:34</itunes:duration>
            </item>
            <item>
              <title>No audio</title>
              <description>Bonus text post</description>
            </item>
            <item>
              <title>Third episode</title>
              <guid>ep-3</guid>
              <enclosure url="https://example.com/3.mp3" length="999" type="audio/mpeg"/>
              <podcast:chapters url="https://example.com/3.chapters.json"/>
              <podcast:season>4</podcast:season>
              <podcast:episode>2</podcast:episode>
            </item>
          </channel>
        </rss>
    """.trimIndent()

    @Test
    fun `normalises the channel and skips items without audio`() = runTest {
        val podcast = parser.parse(rss)

        assertEquals("Example Podcast", podcast.title)
        assertEquals("Channel Author", podcast.author)
        assertEquals("Channel description", podcast.descriptionHtml)
        assertEquals("https://example.com/cover.jpg", podcast.imageUrl)
        assertEquals(3, podcast.episodes.size)
    }

    @Test
    fun `enclosures win and media content is the fallback`() = runTest {
        val podcast = parser.parse(rss)

        val first = podcast.episodes[0]
        assertEquals("ep-1", first.guid)
        assertEquals("https://example.com/1.mp3", first.audioUrl)
        assertEquals(12345L, first.audioLengthBytes)
        assertEquals("audio/mpeg", first.audioMimeType)
        assertEquals(3723L, first.durationSeconds)
        assertEquals(2, first.seasonNumber)
        assertEquals(7, first.episodeNumber)
        assertEquals("https://example.com/1.chapters.json", first.chaptersUrl)

        val second = podcast.episodes[1]
        assertEquals("https://example.com/2.mp3", second.audioUrl)
        assertEquals(754L, second.durationSeconds)
    }

    @Test
    fun `podcast namespace season and episode fill iTunes gaps`() = runTest {
        val third = parser.parse(rss).episodes[2]
        assertEquals(4, third.seasonNumber)
        assertEquals(2, third.episodeNumber)
        assertEquals("https://example.com/3.chapters.json", third.chaptersUrl)
    }

    @Test
    fun `non-https audio is parsed and left for the UI to mark`() = runTest {
        val insecure = rss.replace(
            "https://example.com/1.mp3",
            "http://insecure.example/1.mp3",
        )
        assertEquals("http://insecure.example/1.mp3", parser.parse(insecure).episodes[0].audioUrl)
    }

    @Test
    fun `guid-less episodes keep their chapters when an empty item shifts the order`() = runTest {
        val v1 = """
            <?xml version="1.0"?>
            <rss version="2.0" xmlns:podcast="https://podcastindex.org/namespace/1.0">
              <channel>
                <title>Shift</title>
                <item>
                  <title>First</title>
                  <enclosure url="https://example.com/a.mp3" type="audio/mpeg"/>
                  <podcast:chapters url="https://example.com/a.json"/>
                </item>
                <item>
                  <title>Second</title>
                  <enclosure url="https://example.com/b.mp3" type="audio/mpeg"/>
                  <podcast:chapters url="https://example.com/b.json"/>
                </item>
              </channel>
            </rss>
        """.trimIndent()
        val v2 = v1.replace("<title>Shift</title>", "<title>Shift</title><item/>")

        val before = parser.parse(v1).episodes.associateBy { it.title }
        val after = parser.parse(v2).episodes.associateBy { it.title }

        assertEquals("https://example.com/a.json", before.getValue("First").chaptersUrl)
        assertEquals("https://example.com/b.json", before.getValue("Second").chaptersUrl)
        assertEquals("https://example.com/a.json", after.getValue("First").chaptersUrl)
        assertEquals("https://example.com/b.json", after.getValue("Second").chaptersUrl)
    }

    @Test
    fun `guid-less episodes keep their supplement when media content precedes the enclosure`() = runTest {
        val mixed = """
            <?xml version="1.0"?>
            <rss version="2.0"
                xmlns:podcast="https://podcastindex.org/namespace/1.0"
                xmlns:media="http://search.yahoo.com/mrss/">
              <channel>
                <title>Mixed</title>
                <item>
                  <title>First</title>
                  <media:content url="https://example.com/a.mp3" type="audio/mpeg"/>
                  <enclosure url="https://example.com/a-fallback.mp3" type="audio/mpeg"/>
                  <podcast:chapters url="https://example.com/a.json"/>
                  <podcast:season>5</podcast:season>
                  <podcast:episode>9</podcast:episode>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val episode = parser.parse(mixed).episodes.single()

        assertEquals("https://example.com/a.mp3", episode.audioUrl)
        assertEquals("https://example.com/a.json", episode.chaptersUrl)
        assertEquals(5, episode.seasonNumber)
        assertEquals(9, episode.episodeNumber)
    }

    @Test
    fun `guid-less episodes keep their supplement with an untyped enclosure`() = runTest {
        val untyped = """
            <?xml version="1.0"?>
            <rss version="2.0"
                xmlns:podcast="https://podcastindex.org/namespace/1.0"
                xmlns:media="http://search.yahoo.com/mrss/">
              <channel>
                <title>Untyped</title>
                <item>
                  <title>First</title>
                  <enclosure url="https://example.com/b-fallback.mp3"/>
                  <media:content url="https://example.com/b.mp3" type="audio/mpeg"/>
                  <podcast:chapters url="https://example.com/b.json"/>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val episode = parser.parse(untyped).episodes.single()

        assertEquals("https://example.com/b.mp3", episode.audioUrl)
        assertEquals("https://example.com/b.json", episode.chaptersUrl)
    }

    @Test
    fun `items without titles are skipped`() = runTest {
        val noTitle = rss.replace("<title>Second episode</title>", "")
        val episodes = parser.parse(noTitle).episodes
        assertEquals(2, episodes.size)
        assertNull(episodes.firstOrNull { it.guid == "ep-2" })
    }
}
