package com.crowleysimon.podcasts.diagnostics

/**
 * Append-only event log used to diagnose issues reported from release builds.
 *
 * Implementations must be safe to call from any thread and must never throw:
 * logging is best-effort and must not change app behaviour. Messages should be
 * useful to a developer reading the exported report, and must not include
 * credentials or secrets.
 */
interface DiagnosticLog {
    fun info(category: String, message: String)

    fun warn(category: String, message: String)

    fun error(category: String, message: String, throwable: Throwable? = null)

    /** Returns the stored log text, oldest first, for inclusion in an export. */
    fun read(): String

    companion object {
        val NoOp: DiagnosticLog = object : DiagnosticLog {
            override fun info(category: String, message: String) = Unit

            override fun warn(category: String, message: String) = Unit

            override fun error(category: String, message: String, throwable: Throwable?) = Unit

            override fun read(): String = ""
        }
    }
}
