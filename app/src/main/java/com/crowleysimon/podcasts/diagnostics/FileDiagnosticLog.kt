package com.crowleysimon.podcasts.diagnostics

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.Clock
import java.time.format.DateTimeFormatter

/**
 * Bounded, file-backed [DiagnosticLog].
 *
 * Entries are appended to `files/diagnostics/podcasts.log` (plus one rotated
 * archive `podcasts.log.1`), so the exported report can include events from
 * earlier launches as well as the current one. Storage is capped at
 * [maxBytes] per file; when the active file would exceed the cap it is rotated
 * over the archive, dropping the oldest entries.
 */
class FileDiagnosticLog(
    @ApplicationContext private val context: Context,
    private val clock: Clock,
    private val directory: File = File(context.filesDir, DIAGNOSTICS_DIR),
    private val maxBytes: Int = DEFAULT_MAX_BYTES,
) : DiagnosticLog {
    private val lock = Any()
    private val currentFile = File(directory, LOG_FILE)
    private val archiveFile = File(directory, ARCHIVE_FILE)

    override fun info(category: String, message: String) {
        append("INFO", category, message, throwable = null)
    }

    override fun warn(category: String, message: String) {
        append("WARN", category, message, throwable = null)
    }

    override fun error(category: String, message: String, throwable: Throwable?) {
        append("ERROR", category, message, throwable)
    }

    override fun read(): String = synchronized(lock) {
        DiagnosticSanitizer.sanitize(
            buildString {
                for (file in listOf(archiveFile, currentFile)) {
                    if (!file.exists()) continue
                    runCatching { append(file.readText(Charsets.UTF_8)) }
                }
            },
        )
    }

    private fun append(level: String, category: String, message: String, throwable: Throwable?) {
        val entry = formatEntry(level, category, message, throwable)
        synchronized(lock) {
            runCatching {
                if (!directory.exists()) directory.mkdirs()
                val bytes = entry.toByteArray(Charsets.UTF_8)
                if (currentFile.exists() && currentFile.length() > 0 && currentFile.length() + bytes.size > maxBytes) {
                    rotate()
                }
                currentFile.appendBytes(bytes)
            }
        }
    }

    private fun rotate() {
        if (archiveFile.exists()) archiveFile.delete()
        if (!currentFile.renameTo(archiveFile)) {
            currentFile.delete()
        }
    }

    private fun formatEntry(
        level: String,
        category: String,
        message: String,
        throwable: Throwable?,
    ): String {
        val timestamp = DateTimeFormatter.ISO_INSTANT.format(clock.instant())
        val oneLineMessage = DiagnosticSanitizer.sanitize(message)
            .replace('\n', ' ')
            .replace('\r', ' ')
            .take(MAX_MESSAGE_CHARS)
        val text = buildString {
            append(timestamp)
            append(' ')
            append(level)
            append(" [")
            append(category)
            append("] ")
            append(oneLineMessage)
            append('\n')
            if (throwable != null) {
                val trace = DiagnosticSanitizer.sanitize(throwable.stackTraceToString())
                    .trimEnd()
                    .take(MAX_TRACE_CHARS)
                trace.lineSequence().forEach { line ->
                    append("    ")
                    append(line)
                    append('\n')
                }
            }
        }
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size <= maxBytes) return text
        // Keep the newest entry even if a huge stack trace would otherwise
        // exceed the whole file budget.
        return text.take(maxBytes.coerceAtLeast(1)) + "\n"
    }

    companion object {
        const val DEFAULT_MAX_BYTES: Int = 512 * 1024
        const val DIAGNOSTICS_DIR: String = "diagnostics"
        const val LOG_FILE: String = "podcasts.log"
        const val ARCHIVE_FILE: String = "podcasts.log.1"
        private const val MAX_MESSAGE_CHARS = 2_000
        private const val MAX_TRACE_CHARS = 8_000
    }
}
