package com.crowleysimon.podcasts.network

interface FeedFetcher {
    suspend fun fetch(url: String, etag: String?, lastModified: String?): FetchResult
}
