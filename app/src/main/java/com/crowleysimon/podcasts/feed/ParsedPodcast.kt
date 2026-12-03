package com.crowleysimon.podcasts.feed

data class ParsedEpisode(
    val guid: String?,
    val title: String,
    val descriptionHtml: String?,
    val link: String?,
    val audioUrl: String,
    val audioLengthBytes: Long?,
    val audioMimeType: String?,
    val durationSeconds: Long?,
    val publishedAt: Long?,
    val imageUrl: String?,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val chaptersUrl: String?,
)

data class ParsedPodcast(
    val title: String,
    val author: String?,
    val descriptionHtml: String?,
    val imageUrl: String?,
    val siteUrl: String?,
    val episodes: List<ParsedEpisode>,
)
