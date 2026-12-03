package com.crowleysimon.podcasts.network

data class PodcastSearchResult(
    val collectionId: Long?,
    val title: String,
    val author: String?,
    val feedUrl: String,
    val artworkUrl: String?,
    val trackCount: Int?,
    val genre: String?,
    val country: String?,
)

interface PodcastSearchClient {
    suspend fun search(term: String): List<PodcastSearchResult>
}
