package com.crowleysimon.podcasts.playback.library

import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeFilter
import com.crowleysimon.podcasts.data.EpisodeListItem
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.QueueListItem
import android.content.Context
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.data.QueueRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

@Singleton
class PodcastLibrary @Inject constructor(
    private val podcasts: PodcastRepository,
    private val episodes: EpisodeRepository,
    private val downloads: DownloadRepository,
    private val queue: QueueRepository,
    @ApplicationContext private val context: Context,
) : LibrarySource {

    override suspend fun root(): List<LibraryEntry> = listOf(
        LibraryEntry(id = QUEUE_ID, title = context.getString(R.string.title_queue), isBrowsable = true),
        LibraryEntry(id = SHOWS_ID, title = context.getString(R.string.title_subscriptions), isBrowsable = true),
        LibraryEntry(id = RECENT_ID, title = context.getString(R.string.title_recent), isBrowsable = true),
        LibraryEntry(id = DOWNLOADS_ID, title = context.getString(R.string.title_downloads), isBrowsable = true),
    )

    override suspend fun children(parentId: String, page: Int, pageSize: Int): List<LibraryEntry> {
        val all = when {
            parentId == ROOT_ID -> root()
            parentId == QUEUE_ID -> queue.queueEntries().map(::episodeEntry)
            parentId == SHOWS_ID -> podcasts.activePodcasts()
                .sortedBy { it.title.lowercase() }
                .map(::podcastEntry)

            parentId == RECENT_ID ->
                episodes.observeLatestEpisodes(RECENT_LIMIT).first().map(::episodeEntry)

            parentId == DOWNLOADS_ID ->
                downloads.observeDownloaded().first().map(::episodeEntry)

            parentId.startsWith(PODCAST_PREFIX) -> episodes
                .observeShowEpisodes(parentId.removePrefix(PODCAST_PREFIX), EpisodeFilter.ALL)
                .first()
                .take(SHOW_EPISODES_LIMIT)
                .map(::episodeEntry)

            else -> emptyList()
        }
        return all.page(page, pageSize)
    }

    override suspend fun item(id: String): LibraryEntry? = when {
        id == ROOT_ID -> LibraryEntry(id = ROOT_ID, title = context.getString(R.string.app_name), isBrowsable = true)
        id.startsWith(PODCAST_PREFIX) ->
            podcasts.getPodcast(id.removePrefix(PODCAST_PREFIX))
                ?.takeIf { it.deletedAt == null }
                ?.let(::podcastEntry)

        id.startsWith(EPISODE_PREFIX) ->
            episodes.getEpisode(id.removePrefix(EPISODE_PREFIX))?.let { episode ->
                val podcast = podcasts.getPodcast(episode.podcastId)
                if (podcast?.deletedAt == null) {
                    episodeEntry(episode, podcast?.title, podcast?.imageUrl)
                } else {
                    null
                }
            }

        else -> null
    }

    override suspend fun search(query: String): List<LibraryEntry> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val matchedEpisodes = episodes.searchEpisodes(trimmed, SEARCH_EPISODE_LIMIT)
            .first()
            .map(::episodeEntry)
        val matchedShows = podcasts.searchPodcasts(trimmed, SEARCH_SHOW_LIMIT)
            .first()
            .map(::podcastEntry)
        return matchedEpisodes + matchedShows
    }

    private fun episodeEntry(item: EpisodeListItem): LibraryEntry = episodeEntry(
        episode = item.episode,
        podcastTitle = item.podcastTitle,
        podcastImageUrl = item.podcastImageUrl,
    )

    private fun episodeEntry(item: QueueListItem): LibraryEntry = LibraryEntry(
        id = episodeItemId(item.episodeId),
        title = item.episodeTitle,
        subtitle = item.podcastTitle,
        artworkUri = item.imageUrl,
        durationMs = item.durationSeconds?.times(1000),
        audioUrl = item.audioUrl,
        downloadPath = item.downloadPath?.takeIf { item.downloadState == DownloadState.DOWNLOADED.name },
        isPlayable = true,
    )

    private fun episodeEntry(
        episode: com.crowleysimon.podcasts.data.EpisodeEntity,
        podcastTitle: String?,
        podcastImageUrl: String?,
    ): LibraryEntry = LibraryEntry(
        id = episodeItemId(episode.id),
        title = episode.title,
        subtitle = podcastTitle,
        artworkUri = episode.imageUrl ?: podcastImageUrl,
        durationMs = episode.durationSeconds?.times(1000),
        audioUrl = episode.audioUrl,
        downloadPath = episode.downloadPath?.takeIf { episode.downloadState == DownloadState.DOWNLOADED.name },
        isPlayable = true,
    )

    private fun podcastEntry(podcast: PodcastEntity): LibraryEntry = LibraryEntry(
        id = podcastItemId(podcast.id),
        title = podcast.title,
        subtitle = podcast.author,
        artworkUri = podcast.imageUrl,
        isBrowsable = true,
    )

    private fun <T> List<T>.page(page: Int, pageSize: Int): List<T> {
        val size = pageSize.coerceAtLeast(1)
        val offset = page.coerceAtLeast(0).toLong() * size
        if (offset >= this.size.toLong()) return emptyList()
        return drop(offset.toInt()).take(size)
    }

    companion object {
        const val ROOT_ID = "root"
        const val QUEUE_ID = "root/queue"
        const val SHOWS_ID = "root/shows"
        const val RECENT_ID = "root/recent"
        const val DOWNLOADS_ID = "root/downloads"
        const val PAGE_SIZE = 50
        const val RECENT_LIMIT = 50
        const val SHOW_EPISODES_LIMIT = 100
        const val SEARCH_EPISODE_LIMIT = 20
        const val SEARCH_SHOW_LIMIT = 10

        private const val PODCAST_PREFIX = "podcast:"
        private const val EPISODE_PREFIX = "episode:"

        fun podcastItemId(podcastId: String): String = "$PODCAST_PREFIX$podcastId"
        fun episodeItemId(episodeId: String): String = "$EPISODE_PREFIX$episodeId"

        fun episodeIdFromItemId(itemId: String): String? =
            itemId.removePrefix(EPISODE_PREFIX).takeIf { itemId.startsWith(EPISODE_PREFIX) && it.isNotEmpty() }
    }
}
