package com.crowleysimon.podcasts.di

import android.content.Context
import com.crowleysimon.podcasts.downloads.DownloadNotifier
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.downloads.DownloadWorkInspector
import com.crowleysimon.podcasts.downloads.DownloadWorkStatus
import com.crowleysimon.podcasts.downloads.Downloader
import com.crowleysimon.podcasts.downloads.WorkManagerDownloadScheduler
import com.crowleysimon.podcasts.feed.ChaptersClient
import com.crowleysimon.podcasts.feed.FeedParser
import com.crowleysimon.podcasts.feed.ParsedPodcast
import com.crowleysimon.podcasts.network.FeedFetcher
import com.crowleysimon.podcasts.network.FetchResult
import com.crowleysimon.podcasts.network.NetworkStatus
import com.crowleysimon.podcasts.network.PodcastSearchClient
import com.crowleysimon.podcasts.notifications.AndroidEpisodeNotifier
import com.crowleysimon.podcasts.notifications.EpisodeNotifier
import com.crowleysimon.podcasts.notifications.NotificationPermission
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.FakeChaptersClient
import com.crowleysimon.podcasts.testing.FakeDownloadNotifier
import com.crowleysimon.podcasts.testing.FakeDownloadScheduler
import com.crowleysimon.podcasts.testing.FakeDownloader
import com.crowleysimon.podcasts.testing.FakeEpisodeNotifier
import com.crowleysimon.podcasts.testing.FakeFeedFetcher
import com.crowleysimon.podcasts.testing.FakeFeedParser
import com.crowleysimon.podcasts.testing.FakeNetworkStatus
import com.crowleysimon.podcasts.testing.FakeNotificationPermission
import com.crowleysimon.podcasts.testing.FakePodcastSearchClient
import com.crowleysimon.podcasts.testing.FakeRefreshScheduler
import com.crowleysimon.podcasts.testing.FakeRefresher
import com.crowleysimon.podcasts.testing.MockPodcastNetworkRule
import com.crowleysimon.podcasts.testing.TestPodcastNetwork
import com.crowleysimon.podcasts.work.RefreshScheduler
import com.crowleysimon.podcasts.work.RefreshSummary
import com.crowleysimon.podcasts.work.Refresher
import com.crowleysimon.podcasts.work.WorkManagerRefreshScheduler
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope

/**
 * One-shot switches, set in a test's `@Before` *before* `hiltRule.inject()`,
 * that put a production binding on the graph for that test only. Default off,
 * so every other test keeps the cheap fake; reset in `@After`.
 *
 * The pattern is Weather's `TestTileSourceBinding.useProduction`: the graph
 * resolves the provider lazily, so a switch flipped before the first injection
 * wins, and a singleton resolved as the fake can never turn real mid-test.
 */
object TestProductionBindings {
    @Volatile
    var useRealEpisodeNotifier: Boolean = false

    @Volatile
    var useRealDownloadScheduler: Boolean = false

    @Volatile
    var useRealRefreshScheduler: Boolean = false

    fun reset() {
        useRealEpisodeNotifier = false
        useRealDownloadScheduler = false
        useRealRefreshScheduler = false
    }
}

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [BindingsModule::class])
object TestBindingsModule {
    /**
     * Everything below the ViewModels is a late-bound proxy: the cheap stub by
     * default, or the real fetcher/parser/runner against a [MockPodcastNetworkRule]
     * when the test installed one. Resolving the delegate on every call rather than
     * once at injection time is what lets a test install the real pipeline from
     * `@Before`, after the Compose rule has already launched `MainActivity`.
     */
    @Provides
    @Singleton
    fun provideFeedFetcher(): FeedFetcher = object : FeedFetcher {
        private val fallback = FakeFeedFetcher()

        override suspend fun fetch(url: String, etag: String?, lastModified: String?): FetchResult =
            TestPodcastNetwork.fetch(url, etag, lastModified)
                ?: fallback.fetch(url, etag, lastModified)
    }

    @Provides
    @Singleton
    fun provideFeedParser(): FeedParser = object : FeedParser {
        private val fallback = FakeFeedParser()

        override suspend fun parse(xml: String): ParsedPodcast =
            TestPodcastNetwork.parse(xml) ?: fallback.parse(xml)
    }

    @Provides
    @Singleton
    fun provideRefresher(): Refresher = object : FakeRefresher() {
        // A real refresher when the test installed one, and the counted stub otherwise —
        // subclassing rather than wrapping keeps `refresher as FakeRefresher` working for
        // the tests that count refreshes.
        override suspend fun refreshAll(): RefreshSummary =
            TestPodcastNetwork.refreshAll() ?: super.refreshAll()

        override suspend fun refreshFeed(podcastId: String): RefreshSummary =
            TestPodcastNetwork.refreshFeed(podcastId) ?: super.refreshFeed(podcastId)
    }

    @Provides
    @Singleton
    fun provideRefreshScheduler(
        @ApplicationContext context: Context,
        settings: SettingsStore,
        scope: CoroutineScope,
    ): RefreshScheduler =
        if (TestProductionBindings.useRealRefreshScheduler) {
            WorkManagerRefreshScheduler(context, settings, scope)
        } else {
            FakeRefreshScheduler()
        }

    @Provides
    @Singleton
    fun provideEpisodeNotifier(@ApplicationContext context: Context): EpisodeNotifier =
        if (TestProductionBindings.useRealEpisodeNotifier) {
            AndroidEpisodeNotifier(context)
        } else {
            FakeEpisodeNotifier()
        }

    @Provides
    @Singleton
    fun provideNotificationPermission(): NotificationPermission = FakeNotificationPermission()

    @Provides
    @Singleton
    fun providePodcastSearchClient(): PodcastSearchClient = FakePodcastSearchClient()

    @Provides
    @Singleton
    fun provideNetworkStatus(): NetworkStatus = FakeNetworkStatus()

    @Provides
    @Singleton
    fun provideChaptersClient(): ChaptersClient = FakeChaptersClient()

    @Provides
    @Singleton
    fun provideDownloader(): Downloader = FakeDownloader()

    @Provides
    @Singleton
    fun provideDownloadScheduler(
        @ApplicationContext context: Context,
        settings: SettingsStore,
        scope: CoroutineScope,
    ): DownloadScheduler =
        if (TestProductionBindings.useRealDownloadScheduler) {
            WorkManagerDownloadScheduler(context, settings, scope)
        } else {
            FakeDownloadScheduler()
        }

    @Provides
    @Singleton
    fun provideRecordingDownloadWorkInspector(): RecordingDownloadWorkInspector =
        RecordingDownloadWorkInspector()

    @Provides
    fun provideDownloadWorkInspector(
        inspector: RecordingDownloadWorkInspector,
    ): DownloadWorkInspector = inspector

    @Provides
    @Singleton
    fun provideDownloadNotifier(@ApplicationContext context: Context): DownloadNotifier =
        FakeDownloadNotifier(context)
}

@Singleton
class RecordingDownloadWorkInspector @Inject constructor() : DownloadWorkInspector {
    val statuses = mutableMapOf<String, DownloadWorkStatus>()
    val queries = mutableListOf<String>()

    override suspend fun statusFor(episodeId: String): DownloadWorkStatus {
        queries += episodeId
        return statuses[episodeId] ?: DownloadWorkStatus.INACTIVE
    }
}
