package com.crowleysimon.podcasts.di

import com.crowleysimon.podcasts.downloads.AndroidDownloadNotifier
import com.crowleysimon.podcasts.downloads.DownloadNotifier
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.downloads.DownloadWorkInspector
import com.crowleysimon.podcasts.downloads.Downloader
import com.crowleysimon.podcasts.downloads.OkHttpDownloader
import com.crowleysimon.podcasts.downloads.WorkManagerDownloadScheduler
import com.crowleysimon.podcasts.downloads.WorkManagerDownloadWorkInspector
import com.crowleysimon.podcasts.feed.ChaptersClient
import com.crowleysimon.podcasts.feed.FeedParser
import com.crowleysimon.podcasts.feed.HttpChaptersClient
import com.crowleysimon.podcasts.feed.PodcastFeedParser
import com.crowleysimon.podcasts.network.AndroidNetworkStatus
import com.crowleysimon.podcasts.network.FeedFetcher
import com.crowleysimon.podcasts.network.HttpFeedFetcher
import com.crowleysimon.podcasts.network.ItunesSearchClient
import com.crowleysimon.podcasts.network.NetworkStatus
import com.crowleysimon.podcasts.network.PodcastSearchClient
import com.crowleysimon.podcasts.notifications.AndroidEpisodeNotifier
import com.crowleysimon.podcasts.notifications.AndroidNotificationPermission
import com.crowleysimon.podcasts.notifications.EpisodeNotifier
import com.crowleysimon.podcasts.notifications.NotificationPermission
import com.crowleysimon.podcasts.work.Refresher
import com.crowleysimon.podcasts.work.RefreshRunner
import com.crowleysimon.podcasts.work.RefreshScheduler
import com.crowleysimon.podcasts.work.WorkManagerRefreshScheduler
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {
    @Binds
    @Singleton
    abstract fun bindFeedFetcher(impl: HttpFeedFetcher): FeedFetcher

    @Binds
    @Singleton
    abstract fun bindFeedParser(impl: PodcastFeedParser): FeedParser

    @Binds
    @Singleton
    abstract fun bindChaptersClient(impl: HttpChaptersClient): ChaptersClient

    @Binds
    @Singleton
    abstract fun bindPodcastSearchClient(impl: ItunesSearchClient): PodcastSearchClient

    @Binds
    @Singleton
    abstract fun bindNetworkStatus(impl: AndroidNetworkStatus): NetworkStatus

    @Binds
    @Singleton
    abstract fun bindRefresher(impl: RefreshRunner): Refresher

    @Binds
    @Singleton
    abstract fun bindRefreshScheduler(impl: WorkManagerRefreshScheduler): RefreshScheduler

    @Binds
    @Singleton
    abstract fun bindEpisodeNotifier(impl: AndroidEpisodeNotifier): EpisodeNotifier

    @Binds
    @Singleton
    abstract fun bindNotificationPermission(impl: AndroidNotificationPermission): NotificationPermission

    @Binds
    @Singleton
    abstract fun bindDownloader(impl: OkHttpDownloader): Downloader

    @Binds
    @Singleton
    abstract fun bindDownloadScheduler(impl: WorkManagerDownloadScheduler): DownloadScheduler

    @Binds
    @Singleton
    abstract fun bindDownloadWorkInspector(impl: WorkManagerDownloadWorkInspector): DownloadWorkInspector

    @Binds
    @Singleton
    abstract fun bindDownloadNotifier(impl: AndroidDownloadNotifier): DownloadNotifier
}
