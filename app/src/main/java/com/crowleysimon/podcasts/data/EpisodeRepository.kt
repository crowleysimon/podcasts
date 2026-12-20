package com.crowleysimon.podcasts.data

import com.crowleysimon.podcasts.feed.ParsedPodcast
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

data class RefreshApplied(val newEpisodeIds: List<String>)

@Singleton
class EpisodeRepository @Inject constructor(
    private val dao: PodcastDao,
    private val clock: Clock,
) {
    fun observeEpisode(id: String): Flow<EpisodeEntity?> = dao.observeEpisode(id)

    suspend fun getEpisode(id: String): EpisodeEntity? = dao.getEpisode(id)

    fun observeLatestEpisodes(limit: Int = 10): Flow<List<EpisodeListItem>> =
        dao.observeLatestEpisodes(limit)

    fun observeNewReleases(
        limit: Int = NEW_RELEASES_LIMIT,
        perPodcastLimit: Int = NEW_RELEASES_PER_SHOW_LIMIT,
    ): Flow<List<EpisodeListItem>> = dao.observeNewReleases(limit, perPodcastLimit)

    fun observeContinueListening(limit: Int = 3): Flow<List<EpisodeListItem>> =
        dao.observeContinueListening(limit)

    fun observeEpisodeListItem(id: String): Flow<EpisodeListItem?> = dao.observeEpisodeListItem(id)

    fun observeShowEpisodes(podcastId: String, filter: EpisodeFilter): Flow<List<EpisodeListItem>> =
        dao.observeShowEpisodes(podcastId, filter.sqlValue)

    fun searchEpisodes(query: String, limit: Int = 5): Flow<List<EpisodeListItem>> =
        dao.searchEpisodes(escapeLike(query), limit)

    private fun escapeLike(value: String): String = value
        .replace("\\", "\\\\")
        .replace("%", "\\%")
        .replace("_", "\\_")

    suspend fun setPlayed(id: String, played: Boolean) {
        val now = clock.millis()
        dao.setPlayed(id, played, if (played) now else null, now)
    }

    suspend fun markAllPlayed(podcastId: String) {
        val now = clock.millis()
        dao.markAllPlayed(podcastId, now, now)
    }

    suspend fun savePlaybackPosition(id: String, positionMs: Long, lastPlayedAt: Long = clock.millis()) =
        dao.setPlaybackPosition(id, positionMs, lastPlayedAt, clock.millis())

    suspend fun setSpeedOverride(id: String, speed: Float?) =
        dao.setSpeedOverride(id, speed, clock.millis())

    suspend fun applyRefreshResult(
        podcast: PodcastEntity,
        parsed: ParsedPodcast,
        fetchedAt: Long,
        etag: String?,
        lastModified: String?,
    ): RefreshApplied {
        val existing = dao.episodesForPodcast(podcast.id).associateBy { it.id }
        val newIds = mutableListOf<String>()
        val changedChapterUrls = parsed.episodes.mapNotNull { item ->
            val id = EpisodeIds.forEpisode(podcast.id, item.guid, item.audioUrl, item.title, item.publishedAt)
            val old = existing[id]
            if (old != null && item.chaptersUrl != null && item.chaptersUrl != old.chaptersUrl) id else null
        }.toSet()
        val rows = parsed.episodes.map { item ->
            val id = EpisodeIds.forEpisode(
                podcastId = podcast.id,
                guid = item.guid,
                audioUrl = item.audioUrl,
                title = item.title,
                publishedAt = item.publishedAt,
            )
            val old = existing[id]
            if (old == null) newIds += id
            EpisodeEntity(
                id = id,
                podcastId = podcast.id,
                guid = item.guid,
                title = item.title,
                descriptionHtml = item.descriptionHtml ?: old?.descriptionHtml,
                link = item.link ?: old?.link,
                audioUrl = item.audioUrl,
                audioLengthBytes = item.audioLengthBytes ?: old?.audioLengthBytes,
                audioMimeType = item.audioMimeType ?: old?.audioMimeType,
                durationSeconds = item.durationSeconds ?: old?.durationSeconds,
                publishedAt = item.publishedAt ?: old?.publishedAt,
                imageUrl = item.imageUrl ?: old?.imageUrl,
                seasonNumber = item.seasonNumber ?: old?.seasonNumber,
                episodeNumber = item.episodeNumber ?: old?.episodeNumber,
                chaptersUrl = item.chaptersUrl ?: old?.chaptersUrl,
                chaptersFetchedAt = if (id in changedChapterUrls) null else old?.chaptersFetchedAt,
                played = old?.played ?: false,
                playedAt = old?.playedAt,
                playbackPositionMs = old?.playbackPositionMs ?: 0,
                lastPlayedAt = old?.lastPlayedAt,
                speedOverride = old?.speedOverride,
                downloadState = old?.downloadState ?: DownloadState.NONE.name,
                downloadPath = old?.downloadPath,
                downloadedBytes = old?.downloadedBytes ?: 0,
                downloadTotalBytes = old?.downloadTotalBytes,
                downloadError = old?.downloadError,
                downloadAttempts = old?.downloadAttempts ?: 0,
                firstSeenAt = old?.firstSeenAt ?: fetchedAt,
                updatedAt = fetchedAt,
            )
        }
        changedChapterUrls.forEach { dao.deleteChaptersForEpisode(it) }
        dao.upsertEpisodes(rows)
        dao.upsertPodcast(
            podcast.copy(
                title = parsed.title,
                author = parsed.author ?: podcast.author,
                descriptionHtml = parsed.descriptionHtml ?: podcast.descriptionHtml,
                imageUrl = parsed.imageUrl ?: podcast.imageUrl,
                siteUrl = parsed.siteUrl ?: podcast.siteUrl,
                lastFetchedAt = fetchedAt,
                lastResult = "success",
                etag = etag,
                lastModified = lastModified,
                errorMessage = null,
                updatedAt = fetchedAt,
            ),
        )
        return RefreshApplied(newEpisodeIds = newIds)
    }

    companion object {
        const val NEW_RELEASES_LIMIT: Int = 100
        const val NEW_RELEASES_PER_SHOW_LIMIT: Int = 10
    }
}
