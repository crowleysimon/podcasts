package com.crowleysimon.podcasts.feed

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

data class SupplementEpisode(
    val chaptersUrl: String?,
    val season: Int?,
    val episode: Int?,
)

object PodcastXmlSupplement {
    data class Data(
        val byIndex: List<SupplementEpisode>,
        val byGuid: Map<String, SupplementEpisode>,
        val byEnclosure: Map<String, SupplementEpisode>,
    ) {
        fun forItem(index: Int, guid: String?, audioUrl: String? = null): SupplementEpisode {
            val guidKey = guid?.takeIf { it.isNotBlank() }
            val enclosureKey = audioUrl?.takeIf { it.isNotBlank() }
            if (guidKey != null) {
                byGuid[guidKey]?.let { return it }
                if (enclosureKey != null) byEnclosure[enclosureKey]?.let { return it }
                return SupplementEpisode(null, null, null)
            }
            if (enclosureKey != null) {
                return byEnclosure[enclosureKey] ?: SupplementEpisode(null, null, null)
            }
            return byIndex.getOrNull(index) ?: SupplementEpisode(null, null, null)
        }
    }

    fun parse(xml: String): Data {
        val document = runCatching { Jsoup.parse(xml, "", Parser.xmlParser()) }.getOrNull()
            ?: return Data(emptyList(), emptyMap(), emptyMap())
        val items = document.select("item")
        val supplements = items.map { it.toSupplement() }
        val byGuid = items.mapIndexedNotNull { index, item ->
            val guid = item.childText("guid")?.takeIf { it.isNotBlank() } ?: return@mapIndexedNotNull null
            guid to supplements[index]
        }.toMap()
        val byEnclosure = items.flatMapIndexed { index, item ->
            item.audioUrls().map { it to supplements[index] }
        }.toMap()
        return Data(supplements, byGuid, byEnclosure)
    }

    private fun Element.toSupplement(): SupplementEpisode = SupplementEpisode(
        chaptersUrl = child("chapters")?.attr("url")?.takeIf { it.isNotBlank() },
        season = childText("season")?.toIntOrNull(),
        episode = childText("episode")?.toIntOrNull(),
    )

    private fun Element.audioUrls(): List<String> =
        children()
            .filter {
                it.localName().equals("enclosure", ignoreCase = true) ||
                    it.tagName().equals("media:content", ignoreCase = true)
            }
            .mapNotNull { it.attr("url").takeIf { url -> url.isNotBlank() } }
            .distinct()

    private fun Element.child(localName: String): Element? =
        children().firstOrNull { it.localName().equals(localName, ignoreCase = true) }

    private fun Element.childText(localName: String): String? =
        child(localName)?.text()?.trim()

    private fun Element.localName(): String = tagName().substringAfterLast(':')
}
