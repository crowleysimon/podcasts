package com.crowleysimon.podcasts.diagnostics

import com.crowleysimon.podcasts.testing.RecordingLog
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticCrashHandlerTest {
    @Test
    fun `uncaught exceptions are logged then handed to the previous handler`() {
        val log = RecordingLog()
        var delegated: Throwable? = null
        val previous = Thread.UncaughtExceptionHandler { _, throwable -> delegated = throwable }
        val original = Thread.getDefaultUncaughtExceptionHandler()
        try {
            Thread.setDefaultUncaughtExceptionHandler(previous)

            installDiagnosticCrashHandler(log)
            val error = IllegalStateException("boom")
            Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), error)

            assertSame(error, delegated)
            val text = log.read()
            assertTrue("crash missing from:\n$text", text.contains("Uncaught exception"))
            assertTrue("cause missing from:\n$text", text.contains("boom"))
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(original)
        }
    }
}
