package com.crowleysimon.podcasts.downloads

import com.crowleysimon.podcasts.data.EpisodeEntity

sealed interface DownloadResult {
    data class Success(val path: String, val bytes: Long) : DownloadResult
    data class Failure(val message: String, val retryable: Boolean) : DownloadResult
}

interface Downloader {
    suspend fun download(
        episode: EpisodeEntity,
        onProgress: suspend (downloaded: Long, total: Long?) -> Unit,
    ): DownloadResult
}
