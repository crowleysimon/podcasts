package com.crowleysimon.podcasts.feed

object PodcastDurationParser {
    fun parse(raw: String?): Long? {
        val value = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (value.startsWith('-')) return null
        val parts = value.split(':')
        val parsed = when (parts.size) {
            1 -> parts[0].toDoubleOrNull()?.toLong()
            2 -> seconds(parts[0], parts[1])
            3 -> seconds(parts[0], parts[1], parts[2])
            else -> null
        }
        return parsed?.takeIf { it >= 0 }
    }

    private fun seconds(vararg parts: String): Long? {
        val values = parts.map { it.toDoubleOrNull() ?: return null }
        return when (values.size) {
            2 -> (values[0] * 60 + values[1]).toLong()
            3 -> (values[0] * 3600 + values[1] * 60 + values[2]).toLong()
            else -> null
        }
    }
}
