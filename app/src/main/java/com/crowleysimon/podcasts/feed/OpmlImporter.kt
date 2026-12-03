package com.crowleysimon.podcasts.feed

import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.network.FeedUrl
import javax.inject.Inject
import javax.inject.Singleton

data class ImportSummary(
    val added: Int,
    val duplicates: Int,
    val failed: Int,
    val failedFeeds: List<OpmlFeed> = emptyList(),
)

@Singleton
class OpmlImporter @Inject constructor(
    private val repository: PodcastRepository,
) {
    suspend fun import(xml: String): ImportSummary {
        val feeds = OpmlCodec.parse(xml)
        val seen = mutableSetOf<String>()
        var added = 0
        var duplicates = 0
        val failedFeeds = mutableListOf<OpmlFeed>()
        feeds.forEach { feed ->
            val normalized = FeedUrl.normalize(feed.xmlUrl)
            when {
                !FeedUrl.isHttps(normalized) -> {
                    if (seen.add(normalized)) {
                        failedFeeds += feed.copy(xmlUrl = normalized)
                    } else {
                        duplicates++
                    }
                }

                !seen.add(normalized) -> duplicates++
                repository.getPodcastByUrl(normalized) != null -> duplicates++
                else -> {
                    repository.addPodcast(
                        title = feed.title,
                        feedUrl = normalized,
                        siteUrl = feed.htmlUrl,
                        descriptionHtml = null,
                        author = null,
                        imageUrl = null,
                    )
                    added++
                }
            }
        }
        return ImportSummary(
            added = added,
            duplicates = duplicates,
            failed = failedFeeds.size,
            failedFeeds = failedFeeds,
        )
    }

    suspend fun retry(feed: OpmlFeed): Boolean {
        val normalized = FeedUrl.normalize(FeedUrl.httpsUpgrade(feed.xmlUrl))
        if (!FeedUrl.isHttps(normalized)) return false
        if (repository.getPodcastByUrl(normalized) != null) return true
        repository.addPodcast(
            title = feed.title,
            feedUrl = normalized,
            siteUrl = feed.htmlUrl,
            descriptionHtml = null,
            author = null,
            imageUrl = null,
        )
        return true
    }
}
