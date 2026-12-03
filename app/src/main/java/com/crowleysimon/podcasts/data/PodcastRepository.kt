package com.crowleysimon.podcasts.data

import com.crowleysimon.podcasts.network.FeedUrl
import java.time.Clock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class PodcastRepository @Inject constructor(
    private val dao: PodcastDao,
    private val clock: Clock,
) {
    fun observePodcasts(): Flow<List<PodcastEntity>> = dao.observePodcasts()

    fun observePodcastsWithCounts(): Flow<List<PodcastWithCounts>> = dao.observePodcastsWithCounts()

    fun observePodcast(id: String): Flow<PodcastEntity?> = dao.observePodcast(id)

    fun searchPodcasts(query: String, limit: Int = 3): Flow<List<PodcastEntity>> =
        dao.searchPodcasts(escapeLike(query), limit)

    private fun escapeLike(value: String): String = value
        .replace("\\", "\\\\")
        .replace("%", "\\%")
        .replace("_", "\\_")

    suspend fun getPodcast(id: String): PodcastEntity? = dao.getPodcast(id)

    suspend fun getPodcastByUrl(url: String): PodcastEntity? =
        dao.getPodcastByUrl(FeedUrl.normalize(url))

    suspend fun activePodcasts(): List<PodcastEntity> = dao.activePodcasts()

    suspend fun addPodcast(
        title: String,
        feedUrl: String,
        siteUrl: String?,
        descriptionHtml: String?,
        author: String?,
        imageUrl: String?,
    ): String {
        val normalized = FeedUrl.normalize(feedUrl)
        dao.getPodcastByUrl(normalized)?.let { return it.id }
        val now = clock.millis()
        dao.getDeletedPodcastByUrl(normalized)?.let { deleted ->
            dao.upsertPodcast(
                deleted.copy(
                    title = title,
                    author = author,
                    descriptionHtml = descriptionHtml,
                    imageUrl = imageUrl,
                    siteUrl = siteUrl,
                    deletedAt = null,
                    updatedAt = now,
                ),
            )
            return deleted.id
        }
        val id = UUID.randomUUID().toString()
        dao.upsertPodcast(
            PodcastEntity(
                id = id,
                title = title,
                author = author,
                descriptionHtml = descriptionHtml,
                imageUrl = imageUrl,
                feedUrl = normalized,
                siteUrl = siteUrl,
                lastFetchedAt = null,
                lastResult = null,
                etag = null,
                lastModified = null,
                errorMessage = null,
                createdAt = now,
                updatedAt = now,
            ),
        )
        return id
    }

    suspend fun upsertPodcast(podcast: PodcastEntity) = dao.upsertPodcast(podcast)

    suspend fun deletePodcast(id: String) = dao.softDeletePodcast(id, clock.millis())

    suspend fun setAutoDownload(id: String, enabled: Boolean) =
        dao.setAutoDownload(id, enabled, clock.millis())

    suspend fun setAutoDownloadCount(id: String, count: Int) =
        dao.setAutoDownloadCount(id, count, clock.millis())

    suspend fun setNotifyNewEpisodes(id: String, enabled: Boolean) =
        dao.setNotifyNewEpisodes(id, enabled, clock.millis())

    suspend fun setSkipFirstMs(id: String, ms: Long) =
        dao.setSkipFirstMs(id, ms, clock.millis())

    suspend fun setSkipLastMs(id: String, ms: Long) =
        dao.setSkipLastMs(id, ms, clock.millis())

    suspend fun purgeDeleted(cutoff: Long) = dao.purgeDeletedPodcasts(cutoff)
}
