package com.crowleysimon.podcasts.feed

import com.prof18.rssparser.RssParser
import com.prof18.rssparser.RssParserBuilder
import com.prof18.rssparser.model.RssItem
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class PodcastFeedParser @Inject constructor() : FeedParser {
    private val parser: RssParser = RssParserBuilder().build()

    override suspend fun parse(xml: String): ParsedPodcast = withContext(Dispatchers.IO) {
        val channel = parser.parse(xml)
        val supplement = PodcastXmlSupplement.parse(xml)
        ParsedPodcast(
            title = channel.title?.trim()?.takeIf { it.isNotEmpty() } ?: "Untitled podcast",
            author = channel.itunesChannelData?.author ?: channel.itunesChannelData?.owner?.name,
            descriptionHtml = channel.itunesChannelData?.summary ?: channel.description,
            imageUrl = channel.itunesChannelData?.image ?: channel.image?.url,
            siteUrl = channel.link,
            episodes = channel.items.mapIndexedNotNull { index, item ->
                item.toEpisode(index, supplement)
            },
        )
    }

    private fun RssItem.toEpisode(index: Int, supplement: PodcastXmlSupplement.Data): ParsedEpisode? {
        val episodeTitle = title?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val audio = audio?.takeIf { it.isNotBlank() }
            ?: rawEnclosure?.url?.takeIf { it.isNotBlank() }
            ?: rawMediaContent?.url?.takeIf { it.isNotBlank() }
            ?: return null
        val extra = supplement.forItem(index, guid, audio)
        return ParsedEpisode(
            guid = guid,
            title = episodeTitle,
            descriptionHtml = content ?: description,
            link = link,
            audioUrl = audio,
            audioLengthBytes = rawEnclosure?.length,
            audioMimeType = rawEnclosure?.type ?: rawMediaContent?.type,
            durationSeconds = PodcastDurationParser.parse(itunesItemData?.duration),
            publishedAt = FeedDateParser.parse(pubDate),
            imageUrl = itunesItemData?.image ?: image,
            seasonNumber = itunesItemData?.season?.toIntOrNull() ?: extra.season,
            episodeNumber = itunesItemData?.episode?.toIntOrNull() ?: extra.episode,
            chaptersUrl = extra.chaptersUrl,
        )
    }
}
