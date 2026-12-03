package com.crowleysimon.podcasts.playback.library

data class LibraryEntry(
    val id: String,
    val title: String,
    val subtitle: String? = null,
    val artworkUri: String? = null,
    val durationMs: Long? = null,
    val audioUrl: String? = null,
    val downloadPath: String? = null,
    val isBrowsable: Boolean = false,
    val isPlayable: Boolean = false,
)
