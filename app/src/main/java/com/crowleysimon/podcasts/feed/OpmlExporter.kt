package com.crowleysimon.podcasts.feed

import com.crowleysimon.podcasts.data.PodcastRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

@Singleton
class OpmlExporter @Inject constructor(
    private val repository: PodcastRepository,
) {
    suspend fun export(): String {
        val feeds = repository.observePodcasts().first().map { podcast ->
            OpmlFeed(title = podcast.title, xmlUrl = podcast.feedUrl, htmlUrl = podcast.siteUrl)
        }
        return OpmlCodec.write(feeds)
    }
}
