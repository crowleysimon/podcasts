package com.crowleysimon.podcasts.diagnostics

/**
 * Wraps the process-wide uncaught exception handler so fatal crashes reach the
 * exported log before the original handler (Android's or Sentry's) runs.
 */
fun installDiagnosticCrashHandler(log: DiagnosticLog) {
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
        log.error("crash", "Uncaught exception on thread ${thread.name}", throwable)
        previous?.uncaughtException(thread, throwable)
    }
}
