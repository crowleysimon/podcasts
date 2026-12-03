package com.crowleysimon.podcasts.work

interface Refresher {
    suspend fun refreshAll(): RefreshSummary
    suspend fun refreshFeed(podcastId: String): RefreshSummary
}
