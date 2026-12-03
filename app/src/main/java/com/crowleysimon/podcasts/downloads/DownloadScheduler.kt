package com.crowleysimon.podcasts.downloads

interface DownloadScheduler {
    fun enqueue(episodeId: String, expedited: Boolean)
    fun cancel(episodeId: String)
}
