package com.crowleysimon.podcasts.data

import java.security.MessageDigest

object EpisodeIds {
    fun forEpisode(
        podcastId: String,
        guid: String?,
        audioUrl: String?,
        title: String,
        publishedAt: Long?,
    ): String {
        val key = guid?.takeIf { it.isNotBlank() }
            ?: audioUrl?.takeIf { it.isNotBlank() }
            ?: "$title|${publishedAt ?: 0L}"
        return "${podcastId}_${sha1(key)}"
    }

    private fun sha1(value: String): String =
        MessageDigest.getInstance("SHA-1")
            .digest(value.toByteArray())
            .joinToString("") { byte -> "%02x".format(byte) }
}
