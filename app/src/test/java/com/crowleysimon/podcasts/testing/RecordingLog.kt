package com.crowleysimon.podcasts.testing

import com.crowleysimon.podcasts.diagnostics.DiagnosticLog

/** In-memory [DiagnosticLog] for assertions in tests. */
class RecordingLog : DiagnosticLog {
    private val entries = mutableListOf<String>()

    @Synchronized
    override fun info(category: String, message: String) {
        entries += "INFO [$category] $message"
    }

    @Synchronized
    override fun warn(category: String, message: String) {
        entries += "WARN [$category] $message"
    }

    @Synchronized
    override fun error(category: String, message: String, throwable: Throwable?) {
        entries += buildString {
            append("ERROR [")
            append(category)
            append("] ")
            append(message)
            if (throwable != null) {
                append('\n')
                append(throwable.stackTraceToString())
            }
        }
    }

    @Synchronized
    override fun read(): String = entries.joinToString("\n")
}
