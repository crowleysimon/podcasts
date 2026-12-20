package com.crowleysimon.podcasts.work

import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.downloads.AutoDownloadEnqueuer
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.crowleysimon.podcasts.feed.ChapterRefresher
import com.crowleysimon.podcasts.feed.FeedParser
import com.crowleysimon.podcasts.network.FeedFetcher
import com.crowleysimon.podcasts.network.NetworkStatus
import com.crowleysimon.podcasts.notifications.EpisodeNotifier
import com.crowleysimon.podcasts.settings.SettingsStore
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface PodcastOutcome {
    data class Updated(val newEpisodes: Int, val newEpisodeIds: List<String>) : PodcastOutcome
    data object NotModified : PodcastOutcome
    data object Failed : PodcastOutcome
}

@Singleton
class RefreshRunner @Inject constructor(
    private val podcasts: PodcastRepository,
    private val episodes: EpisodeRepository,
    private val fetcher: FeedFetcher,
    private val parser: FeedParser,
    private val notifier: EpisodeNotifier,
    private val settings: SettingsStore,
    private val chapters: ChapterRefresher,
    private val autoDownload: AutoDownloadEnqueuer,
    private val network: NetworkStatus,
    private val clock: Clock,
    private val log: DiagnosticLog = DiagnosticLog.NoOp,
) : Refresher {
    private val refreshMutex = Mutex()

    override suspend fun refreshAll(): RefreshSummary = refreshMutex.withLock {
        if (!canRefresh()) {
            log.info("refresh", "Refresh all skipped: Wi-Fi only and network is metered")
            return@withLock RefreshSummary(0, 0, skippedMetered = true)
        }
        podcasts.purgeDeleted(clock.millis() - DELETED_RETENTION_MS)
        val active = podcasts.activePodcasts()
        log.info("refresh", "Refresh all started: ${active.size} show(s)")
        var newEpisodes = 0
        var failedPodcasts = 0
        var notifyEpisodes = 0
        var notifyShows = 0
        for (podcast in active) {
            when (val outcome = refreshPodcast(podcast)) {
                is PodcastOutcome.Updated -> {
                    newEpisodes += outcome.newEpisodes
                    autoDownload.enqueue(podcast, outcome.newEpisodeIds)
                    if (outcome.newEpisodes > 0 && podcast.notifyNewEpisodes) {
                        notifyEpisodes += outcome.newEpisodes
                        notifyShows++
                    }
                }

                PodcastOutcome.NotModified -> Unit
                PodcastOutcome.Failed -> failedPodcasts++
            }
        }
        if (notifyEpisodes > 0 && settings.notificationsEnabled.first()) {
            notifier.notifyDigest(notifyEpisodes, notifyShows)
        }
        chapters.refreshPending()
        log.info("refresh", "Refresh all finished: $newEpisodes new, $failedPodcasts failed")
        RefreshSummary(newEpisodes = newEpisodes, failedPodcasts = failedPodcasts)
    }

    override suspend fun refreshFeed(podcastId: String): RefreshSummary = refreshMutex.withLock {
        if (!canRefresh()) {
            log.info("refresh", "Refresh feed $podcastId skipped: Wi-Fi only and network is metered")
            return@withLock RefreshSummary(0, 0, skippedMetered = true)
        }
        val podcast = podcasts.getPodcast(podcastId)
            ?.takeIf { it.deletedAt == null }
            ?: run {
                log.warn("refresh", "Refresh feed skipped: show $podcastId is missing or deleted")
                return@withLock RefreshSummary(0, 0)
            }
        log.info("refresh", "Refresh feed started: ${podcast.title} (${podcast.feedUrl})")
        val summary = when (val outcome = refreshPodcast(podcast)) {
            is PodcastOutcome.Updated -> {
                autoDownload.enqueue(podcast, outcome.newEpisodeIds)
                if (outcome.newEpisodes > 0 && podcast.notifyNewEpisodes &&
                    settings.notificationsEnabled.first()
                ) {
                    notifier.notifyDigest(outcome.newEpisodes, 1)
                }
                RefreshSummary(outcome.newEpisodes, 0)
            }

            PodcastOutcome.NotModified -> RefreshSummary(0, 0)
            PodcastOutcome.Failed -> RefreshSummary(0, 1)
        }
        chapters.refreshPending()
        log.info(
            "refresh",
            "Refresh feed finished for ${podcast.title}: ${summary.newEpisodes} new, ${summary.failedPodcasts} failed",
        )
        summary
    }

    private suspend fun canRefresh(): Boolean =
        !settings.wifiOnly.first() || network.isUnmetered()

    private suspend fun refreshPodcast(podcast: PodcastEntity): PodcastOutcome {
        val now = clock.millis()
        return try {
            val result = fetcher.fetch(podcast.feedUrl, podcast.etag, podcast.lastModified)
            when {
                result.status == 304 -> {
                    log.info("refresh", "${podcast.title}: not modified (${podcast.feedUrl})")
                    podcasts.upsertPodcast(
                        podcast.copy(
                            lastFetchedAt = now,
                            lastResult = "notModified",
                            errorMessage = null,
                            updatedAt = now,
                        ),
                    )
                    PodcastOutcome.NotModified
                }

                result.status in 200..299 && result.body != null -> {
                    val parsed = parser.parse(result.body)
                    val applied = episodes.applyRefreshResult(
                        podcast = podcast,
                        parsed = parsed,
                        fetchedAt = now,
                        etag = result.etag,
                        lastModified = result.lastModified,
                    )
                    log.info(
                        "refresh",
                        "${podcast.title}: updated, ${applied.newEpisodeIds.size} new of " +
                            "${parsed.episodes.size} episode(s) (${podcast.feedUrl})",
                    )
                    PodcastOutcome.Updated(applied.newEpisodeIds.size, applied.newEpisodeIds)
                }

                else -> {
                    val message = "HTTP ${result.status}"
                    log.warn("refresh", "${podcast.title}: refresh failed with $message (${podcast.feedUrl})")
                    podcasts.upsertPodcast(
                        podcast.copy(
                            lastFetchedAt = now,
                            lastResult = "error",
                            errorMessage = message,
                            updatedAt = now,
                        ),
                    )
                    PodcastOutcome.Failed
                }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            log.error("refresh", "${podcast.title}: refresh failed (${podcast.feedUrl})", throwable)
            podcasts.upsertPodcast(
                podcast.copy(
                    lastFetchedAt = now,
                    lastResult = "error",
                    errorMessage = throwable.message ?: throwable::class.java.simpleName,
                    updatedAt = now,
                ),
            )
            PodcastOutcome.Failed
        }
    }

    private companion object {
        const val DELETED_RETENTION_MS = 7L * 24 * 60 * 60 * 1000
    }
}
