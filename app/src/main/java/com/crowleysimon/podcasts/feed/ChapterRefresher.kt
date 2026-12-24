package com.crowleysimon.podcasts.feed

import com.crowleysimon.podcasts.data.ChapterRepository
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

@Singleton
class ChapterRefresher @Inject constructor(
    private val episodes: EpisodeRepository,
    private val chapters: ChapterRepository,
    private val client: ChaptersClient,
    private val clock: Clock,
    private val log: DiagnosticLog = DiagnosticLog.NoOp,
) {
    suspend fun refreshPending(): Int {
        val pending = chapters.pendingEpisodeIds(
            staleBefore = clock.millis() - STALE_AFTER_MS,
            limit = MAX_PER_REFRESH,
        )
        var fetched = 0
        for (episodeId in pending) {
            val url = episodes.getEpisode(episodeId)?.chaptersUrl ?: continue
            val parsed = try {
                client.fetch(url)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                log.error("chapters", "Chapters fetch failed for episode $episodeId ($url)", throwable)
                continue
            }
            chapters.replace(episodeId, parsed, source = CHAPTER_SOURCE)
            fetched++
        }
        return fetched
    }

    companion object {
        const val CHAPTER_SOURCE = "PODCASTING_2_0"
        private const val STALE_AFTER_MS = 30L * 24 * 60 * 60 * 1000
        private const val MAX_PER_REFRESH = 10
    }
}
