package com.crowleysimon.podcasts.feed

import com.crowleysimon.podcasts.data.ParsedChapter
import com.crowleysimon.podcasts.network.readCapped
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

@Serializable
private data class ChaptersResponse(
    val chapters: List<ChapterDto> = emptyList(),
)

@Serializable
private data class ChapterDto(
    val startTime: Double? = null,
    val title: String? = null,
    val img: String? = null,
    val url: String? = null,
    val toc: Boolean? = null,
)

interface ChaptersClient {
    suspend fun fetch(url: String): List<ParsedChapter>
}

@Singleton
class HttpChaptersClient @Inject constructor(
    private val client: OkHttpClient,
) : ChaptersClient {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    override suspend fun fetch(url: String): List<ParsedChapter> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("Chapters HTTP ${response.code}")
            val body = response.body.readCapped(MAX_BODY_BYTES, "Chapters response")
                .ifEmpty { error("Empty chapters response") }
            val parsed = json.decodeFromString<ChaptersResponse>(body).chapters.mapNotNull { chapter ->
                val start = chapter.startTime ?: return@mapNotNull null
                ParsedChapter(
                    startMs = (start * 1000).toLong(),
                    title = chapter.title?.trim().orEmpty(),
                    imageUrl = chapter.img?.takeIf { it.isNotBlank() },
                )
            }
            normaliseChapters(parsed)
        }
    }
    companion object {
        const val MAX_BODY_BYTES: Long = 1024L * 1024
    }
}

internal fun normaliseChapters(chapters: List<ParsedChapter>): List<ParsedChapter> =
    chapters.sortedBy { it.startMs }
        .distinctBy { it.startMs }
        .mapIndexed { index, chapter ->
            chapter.copy(title = chapter.title.ifBlank { "Chapter ${index + 1}" })
        }
