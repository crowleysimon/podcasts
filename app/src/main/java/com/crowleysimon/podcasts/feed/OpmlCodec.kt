package com.crowleysimon.podcasts.feed

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

data class OpmlFeed(val title: String, val xmlUrl: String, val htmlUrl: String?)

object OpmlCodec {
    fun parse(xml: String): List<OpmlFeed> {
        val document = Jsoup.parse(xml, "", Parser.xmlParser())
        val body = document.selectFirst("body") ?: return emptyList()
        val feeds = mutableListOf<OpmlFeed>()
        collect(body, feeds)
        return feeds
    }

    fun write(feeds: List<OpmlFeed>, title: String = "Podcast subscriptions"): String {
        val document = Document("")
        val opml = document.appendElement("opml").attr("version", "2.0")
        opml.appendElement("head").appendElement("title").text(title)
        val body = opml.appendElement("body")
        feeds.forEach { feed ->
            val outline = body.appendElement("outline")
                .attr("type", "rss")
                .attr("text", feed.title)
                .attr("title", feed.title)
                .attr("xmlUrl", feed.xmlUrl)
            feed.htmlUrl?.let { outline.attr("htmlUrl", it) }
        }
        return document.outerHtml()
    }

    private fun collect(element: Element, feeds: MutableList<OpmlFeed>) {
        element.children().forEach { outline ->
            if (!outline.tagName().equals("outline", ignoreCase = true)) return@forEach
            val url = outline.attr("xmlUrl").takeIf { it.isNotBlank() }
            if (url != null) {
                feeds += outline.toFeed(url)
            } else {
                collect(outline, feeds)
            }
        }
    }

    private fun Element.toFeed(url: String): OpmlFeed = OpmlFeed(
        title = attr("text").takeIf { it.isNotBlank() }
            ?: attr("title").takeIf { it.isNotBlank() }
            ?: "Untitled",
        xmlUrl = url,
        htmlUrl = attr("htmlUrl").takeIf { it.isNotBlank() },
    )
}
