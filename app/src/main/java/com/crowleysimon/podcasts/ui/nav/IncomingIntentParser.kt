package com.crowleysimon.podcasts.ui.nav

import android.content.Intent
import java.net.URI

sealed interface IncomingIntent {
    data class FeedUrl(val url: String) : IncomingIntent
    data class OpmlImport(val uriString: String) : IncomingIntent
}

object IncomingIntentParser {
    private val podcastSchemes = setOf("itpc", "pcast", "podcast", "podcasts", "feed")
    private val opmlMimeTypes = setOf("text/x-opml", "text/x-opml+xml")
    private val opmlSchemes = setOf("content", "file")
    private val urlPattern = Regex(
        """(?:https?|itpc|pcast|podcast|podcasts|feed):(?://|https?://)[^\s<>"']+""",
        RegexOption.IGNORE_CASE,
    )
    private val trailingPunctuation = ".,;:!?)]}"

    fun parse(intent: Intent?): IncomingIntent? {
        if (intent == null) return null
        return parse(
            action = intent.action,
            mimeType = intent.type,
            dataString = intent.dataString,
            extraText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(),
        )
    }

    fun parse(
        action: String?,
        mimeType: String?,
        dataString: String?,
        extraText: String?,
    ): IncomingIntent? = when (action) {
        Intent.ACTION_SEND -> parseSend(mimeType, extraText)
        Intent.ACTION_VIEW -> parseView(mimeType, dataString)
        else -> null
    }

    fun normalizePodcastUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null

        val colonIndex = trimmed.indexOf(':')
        if (colonIndex <= 0) return null
        val scheme = trimmed.substring(0, colonIndex).lowercase()
        val afterColon = trimmed.substring(colonIndex + 1)

        val candidate = when {
            scheme == "https" || scheme == "http" -> "$scheme:$afterColon"
            scheme in podcastSchemes -> {
                when {
                    afterColon.startsWith("https://", ignoreCase = true) ->
                        "https://" + afterColon.substring("https://".length)

                    afterColon.startsWith("http://", ignoreCase = true) ->
                        "http://" + afterColon.substring("http://".length)

                    afterColon.startsWith("//") -> {
                        val rest = afterColon.substring(2)
                        when {
                            rest.startsWith("https://", ignoreCase = true) ->
                                "https://" + rest.substring("https://".length)

                            rest.startsWith("http://", ignoreCase = true) ->
                                "http://" + rest.substring("http://".length)

                            else -> "https://$rest"
                        }
                    }

                    else -> return null
                }
            }

            else -> return null
        }

        val uri = runCatching { URI(candidate) }.getOrNull() ?: return null
        val normalizedScheme = uri.scheme?.lowercase() ?: return null
        if (normalizedScheme != "https" && normalizedScheme != "http") return null
        if (uri.host.isNullOrBlank()) return null
        return candidate
    }

    private fun parseSend(mimeType: String?, extraText: String?): IncomingIntent? {
        if (!normalizedMimeType(mimeType).equals("text/plain", ignoreCase = true)) return null
        val text = extraText?.trim().orEmpty()
        if (text.isEmpty()) return null

        val normalized = urlPattern.findAll(text)
            .map { match -> match.value.trimEnd(*trailingPunctuation.toCharArray()) }
            .firstNotNullOfOrNull(::normalizePodcastUrl)
            ?: return null

        return IncomingIntent.FeedUrl(normalized)
    }

    private fun parseView(mimeType: String?, dataString: String?): IncomingIntent? {
        val raw = dataString?.trim().orEmpty()
        if (raw.isEmpty()) return null

        val colonIndex = raw.indexOf(':')
        if (colonIndex <= 0) return null
        val scheme = raw.substring(0, colonIndex).lowercase()

        if (scheme in podcastSchemes) {
            val normalized = normalizePodcastUrl(raw) ?: return null
            return IncomingIntent.FeedUrl(normalized)
        }

        if (scheme in opmlSchemes && isOpmlView(mimeType, raw)) {
            return IncomingIntent.OpmlImport(raw)
        }

        return null
    }

    private fun isOpmlView(mimeType: String?, dataString: String): Boolean {
        val normalizedMime = normalizedMimeType(mimeType)?.lowercase()
        if (normalizedMime in opmlMimeTypes) return true

        val pathPart = dataString
            .substringBefore('#')
            .substringBefore('?')
        return pathPart.endsWith(".opml", ignoreCase = true)
    }

    private fun normalizedMimeType(mimeType: String?): String? =
        mimeType?.substringBefore(';')?.trim()?.takeIf { it.isNotEmpty() }
}
