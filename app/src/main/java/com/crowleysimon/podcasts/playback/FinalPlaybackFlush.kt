package com.crowleysimon.podcasts.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Owns final writes after the player/service main-thread scope has been cancelled. */
internal class FinalPlaybackFlush(
    private val scope: CoroutineScope,
    private val timeoutMs: Long = 5_000,
) {
    fun start(
        savePosition: suspend () -> Unit,
        closeListeningSession: suspend () -> Unit,
        onComplete: (completed: Boolean) -> Unit = {},
    ) {
        scope.launch {
            try {
                val completed = try {
                    withTimeoutOrNull(timeoutMs) {
                        try {
                            savePosition()
                        } finally {
                            // An unavailable position write must not skip an open stats session.
                            closeListeningSession()
                        }
                    } != null
                } catch (_: Throwable) {
                    false
                }
                onComplete(completed)
            } finally {
                scope.cancel()
            }
        }
    }
}
