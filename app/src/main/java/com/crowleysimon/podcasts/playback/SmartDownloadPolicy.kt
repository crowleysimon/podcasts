package com.crowleysimon.podcasts.playback

import com.crowleysimon.podcasts.data.DownloadState

object SmartDownloadPolicy {
    const val THRESHOLD_MS = 30_000L

    fun shouldRequest(
        enabled: Boolean,
        positionMs: Long,
        alreadyRequested: Boolean,
        downloadState: String,
        played: Boolean,
    ): Boolean =
        enabled &&
            positionMs >= THRESHOLD_MS &&
            !alreadyRequested &&
            downloadState == DownloadState.NONE.name &&
            !played

    fun limitsAllow(wifiOnly: Boolean, unmetered: Boolean, storageCapPaused: Boolean): Boolean =
        (!wifiOnly || unmetered) && !storageCapPaused
}
