package com.crowleysimon.podcasts.diagnostics

import java.net.URI

/** Redacts URL credentials and request parameters at every diagnostics boundary. */
internal object DiagnosticSanitizer {
    private val urlPattern = Regex("""(?i)\b(?:https?|content)://[^\s<>"'\[\]{}]+""")

    fun sanitize(text: String): String = urlPattern.replace(text) { match ->
        sanitizeUrl(match.value)
    }

    fun sanitizeUrl(value: String): String {
        // Full stop, comma and semicolon are sentence punctuation in log messages,
        // not useful URL path suffixes. Query/fragment data is stripped below.
        val url = value.trimEnd('.', ',', ';')
        val suffix = value.removePrefix(url)
        return runCatching {
            val uri = URI(url)
            when (uri.scheme?.lowercase()) {
                "content" -> "content://<redacted>"
                "http", "https" -> {
                    // A URI with an invalid authority or escape sequence is not
                    // worth partially retaining: malformed input may hide secrets.
                    val host = uri.host?.takeIf { it.isNotBlank() } ?: return "<redacted-url>$suffix"
                    buildString {
                        append(uri.scheme.lowercase())
                        append("://")
                        append(host)
                        if (uri.port >= 0) append(':').append(uri.port)
                        append(uri.rawPath.orEmpty())
                    } + suffix
                }
                else -> "<redacted-url>$suffix"
            }
        }.getOrElse { "<redacted-url>$suffix" }
    }
}
