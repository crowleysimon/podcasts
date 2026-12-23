package com.crowleysimon.podcasts.network

import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
private data class ItunesSearchResponse(
    val results: List<ItunesResultDto> = emptyList(),
)

@Serializable
private data class ItunesResultDto(
    val collectionId: Long? = null,
    val collectionName: String? = null,
    val artistName: String? = null,
    val feedUrl: String? = null,
    val artworkUrl600: String? = null,
    val trackCount: Int? = null,
    val primaryGenreName: String? = null,
    val country: String? = null,
    val releaseDate: String? = null,
)

@Singleton
class ItunesSearchClient @Inject constructor(
    private val client: OkHttpClient,
) : PodcastSearchClient {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    override suspend fun search(term: String): List<PodcastSearchResult> =
        withContext(Dispatchers.IO) {
            val country = Locale.getDefault().country.ifEmpty { "US" }
            val url = "https://itunes.apple.com/search".toHttpUrl().newBuilder()
                .addQueryParameter("media", "podcast")
                .addQueryParameter("entity", "podcast")
                .addQueryParameter("term", term)
                .addQueryParameter("limit", "25")
                .addQueryParameter("country", country)
                .build()
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("iTunes HTTP ${response.code}")
                val body = response.body.readCapped(MAX_BODY_BYTES, "iTunes search response")
                json.decodeFromString<ItunesSearchResponse>(body).results.mapNotNull { it.toResult() }
            }
        }

    private fun ItunesResultDto.toResult(): PodcastSearchResult? {
        val feed = feedUrl?.takeIf { it.isNotBlank() } ?: return null
        val name = collectionName?.takeIf { it.isNotBlank() } ?: return null
        return PodcastSearchResult(
            collectionId = collectionId,
            title = name,
            author = artistName,
            feedUrl = feed,
            artworkUrl = artworkUrl600,
            trackCount = trackCount,
            genre = primaryGenreName,
            country = country,
        )
    }

    companion object {
        const val MAX_BODY_BYTES: Long = 2L * 1024 * 1024
    }
}
