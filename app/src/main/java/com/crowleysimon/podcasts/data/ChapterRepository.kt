package com.crowleysimon.podcasts.data

import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

data class ParsedChapter(
    val startMs: Long,
    val title: String,
    val imageUrl: String?,
)

@Singleton
class ChapterRepository @Inject constructor(
    private val dao: PodcastDao,
    private val clock: Clock,
) {
    fun observeChapters(episodeId: String): Flow<List<ChapterEntity>> =
        dao.observeChapters(episodeId)

    suspend fun chaptersForEpisode(episodeId: String): List<ChapterEntity> =
        dao.chaptersForEpisode(episodeId)

    suspend fun replace(episodeId: String, chapters: List<ParsedChapter>, source: String) {
        val now = clock.millis()
        dao.replaceChapters(
            episodeId,
            chapters.map { chapter ->
                ChapterEntity(
                    id = "${episodeId}_${chapter.startMs}",
                    episodeId = episodeId,
                    startMs = chapter.startMs,
                    title = chapter.title,
                    imageUrl = chapter.imageUrl,
                    source = source,
                    fetchedAt = now,
                )
            },
            fetchedAt = now,
        )
    }

    suspend fun pendingEpisodeIds(staleBefore: Long, limit: Int): List<String> =
        dao.episodesNeedingChapters(staleBefore, limit)
}
