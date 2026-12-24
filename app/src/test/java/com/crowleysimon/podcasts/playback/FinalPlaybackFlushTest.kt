package com.crowleysimon.podcasts.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FinalPlaybackFlushTest {
    @Test
    fun `flush writes both position and an open stats session off the caller stack`() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        val writes = mutableListOf<String>()

        FinalPlaybackFlush(scope).start(
            savePosition = { writes += "position" },
            closeListeningSession = { writes += "session" },
        )

        assertTrue(writes.isEmpty())
        advanceUntilIdle()
        assertEquals(listOf("position", "session"), writes)
    }

    @Test
    fun `a position failure still closes the stats session`() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        var sessionClosed = false
        var completed: Boolean? = null

        FinalPlaybackFlush(scope).start(
            savePosition = { error("Room unavailable") },
            closeListeningSession = { sessionClosed = true },
            onComplete = { completed = it },
        )
        advanceUntilIdle()

        assertTrue(sessionClosed)
        assertEquals(false, completed)
    }

    @Test
    fun `slow persistence is bounded and its owning scope is cancelled`() = runTest {
        val scope = CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))
        var completed: Boolean? = null

        FinalPlaybackFlush(scope, timeoutMs = 100).start(
            savePosition = { delay(10_000) },
            closeListeningSession = {},
            onComplete = { completed = it },
        )
        advanceUntilIdle()

        assertEquals(false, completed)
        assertFalse(scope.coroutineContext[kotlinx.coroutines.Job]!!.isActive)
    }
}
