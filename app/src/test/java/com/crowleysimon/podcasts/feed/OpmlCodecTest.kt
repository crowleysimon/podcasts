package com.crowleysimon.podcasts.feed

import org.junit.Assert.assertEquals
import org.junit.Test

class OpmlCodecTest {
    private val sample = """
        <?xml version="1.0"?>
        <opml version="2.0">
          <head><title>Subscriptions</title></head>
          <body>
            <outline text="Tech">
              <outline type="rss" text="Example" xmlUrl="https://example.com/feed" htmlUrl="https://example.com"/>
              <outline text="Nested">
                <outline type="rss" title="Deep" xmlUrl="https://deep.example/feed"/>
              </outline>
            </outline>
            <outline type="rss" text="Loose" xmlUrl="https://loose.example/feed"/>
          </body>
        </opml>
    """.trimIndent()

    @Test
    fun `parses and flattens folders`() {
        val feeds = OpmlCodec.parse(sample)

        assertEquals(3, feeds.size)
        assertEquals("https://example.com/feed", feeds[0].xmlUrl)
        assertEquals("https://example.com", feeds[0].htmlUrl)
        assertEquals("Deep", feeds[1].title)
        assertEquals("Loose", feeds[2].title)
    }

    @Test
    fun `writes a flat podcast document that round-trips`() {
        val feeds = OpmlCodec.parse(sample)
        val xml = OpmlCodec.write(feeds)

        assertEquals(true, xml.contains("<title>Podcast subscriptions</title>"))
        assertEquals(feeds, OpmlCodec.parse(xml))
    }
}
