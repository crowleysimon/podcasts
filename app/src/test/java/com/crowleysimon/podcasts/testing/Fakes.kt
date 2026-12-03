package com.crowleysimon.podcasts.testing

import android.app.Notification
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.ParsedChapter
import com.crowleysimon.podcasts.downloads.DownloadNotifier
import com.crowleysimon.podcasts.downloads.DownloadResult
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.downloads.Downloader
import com.crowleysimon.podcasts.feed.ChaptersClient
import com.crowleysimon.podcasts.feed.FeedParser
import com.crowleysimon.podcasts.feed.ParsedPodcast
import com.crowleysimon.podcasts.network.FeedFetcher
import com.crowleysimon.podcasts.network.FetchResult
import com.crowleysimon.podcasts.network.NetworkStatus
import com.crowleysimon.podcasts.network.PodcastSearchClient
import com.crowleysimon.podcasts.network.PodcastSearchResult
import com.crowleysimon.podcasts.notifications.EpisodeNotifier
import com.crowleysimon.podcasts.notifications.NotificationPermission
import com.crowleysimon.podcasts.work.RefreshScheduler
import com.crowleysimon.podcasts.work.RefreshSummary
import com.crowleysimon.podcasts.work.Refresher
import kotlinx.coroutines.CompletableDeferred

class FakeFeedFetcher : FeedFetcher {
    override suspend fun fetch(url: String, etag: String?, lastModified: String?): FetchResult =
        FetchResult(status = 304, body = null, etag = null, lastModified = null)
}

class FakeFeedParser : FeedParser {
    override suspend fun parse(xml: String): ParsedPodcast =
        ParsedPodcast(
            title = "",
            author = null,
            descriptionHtml = null,
            imageUrl = null,
            siteUrl = null,
            episodes = emptyList(),
        )
}

/**
 * Open so the graph can bind a subclass that prefers a real refresher when a test installs
 * one, while every test that never does still sees the same `calls` counter it always did.
 */
open class FakeRefresher : Refresher {
    var calls = 0

    override suspend fun refreshAll(): RefreshSummary {
        calls++
        return RefreshSummary(0, 0)
    }

    override suspend fun refreshFeed(podcastId: String): RefreshSummary {
        calls++
        return RefreshSummary(0, 0)
    }
}

class FakeRefreshScheduler : RefreshScheduler {
    override fun schedulePeriodic() = Unit

    override fun refreshNow() = Unit
}

class FakeNetworkStatus : NetworkStatus {
    override fun isUnmetered(): Boolean = true
}

class FakeNotificationPermission(var granted: Boolean = false) : NotificationPermission {
    override fun isGranted(): Boolean = granted
}

class FakeEpisodeNotifier : EpisodeNotifier {
    val digests = mutableListOf<Pair<Int, Int>>()

    override fun notifyDigest(newEpisodes: Int, podcastCount: Int) {
        digests += newEpisodes to podcastCount
    }
}

class FakePodcastSearchClient : PodcastSearchClient {
    var results: List<PodcastSearchResult> = emptyList()
    var calls = 0
    var error: Throwable? = null
    var gate: CompletableDeferred<Unit>? = null

    override suspend fun search(term: String): List<PodcastSearchResult> {
        calls++
        gate?.await()
        error?.let { throw it }
        return results
    }
}

class FakeChaptersClient : ChaptersClient {
    override suspend fun fetch(url: String): List<ParsedChapter> = emptyList()
}

class FakeDownloader : Downloader {
    override suspend fun download(
        episode: EpisodeEntity,
        onProgress: suspend (downloaded: Long, total: Long?) -> Unit,
    ): DownloadResult = DownloadResult.Failure("not used in tests", retryable = false)
}

class FakeDownloadScheduler : DownloadScheduler {
    val enqueued = mutableListOf<String>()

    override fun enqueue(episodeId: String, expedited: Boolean) {
        enqueued += episodeId
    }

    override fun cancel(episodeId: String) = Unit
}

class FakeDownloadNotifier(private val context: Context) : DownloadNotifier {
    override fun notification(activeCount: Int): Notification =
        NotificationCompat.Builder(context, "downloads")
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading $activeCount")
            .build()

    override fun foregroundInfo(activeCount: Int): ForegroundInfo =
        ForegroundInfo(1, notification(activeCount))
}
