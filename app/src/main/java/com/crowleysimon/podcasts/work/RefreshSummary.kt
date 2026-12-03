package com.crowleysimon.podcasts.work

data class RefreshSummary(
    val newEpisodes: Int,
    val failedPodcasts: Int,
    val skippedMetered: Boolean = false,
)

fun RefreshSummary.displayText(): String =
    if (skippedMetered) "Wi-Fi only — refresh skipped" else "$newEpisodes new · $failedPodcasts failed"
