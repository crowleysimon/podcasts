package com.crowleysimon.podcasts.network

data class FetchResult(
    val status: Int,
    val body: String?,
    val etag: String?,
    val lastModified: String?,
)
