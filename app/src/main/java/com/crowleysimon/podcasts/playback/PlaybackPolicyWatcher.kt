package com.crowleysimon.podcasts.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class PlaybackPolicyWatcher(
    private val scope: CoroutineScope,
    private val tickMs: Long,
    private val isPlaying: () -> Boolean,
    private val positionMs: () -> Long,
    private val durationMs: () -> Long,
    private val skipLastMs: () -> Long,
    private val chapterTargetMs: () -> Long?,
    private val onOutroReached: suspend () -> Unit,
    private val onChapterReached: suspend () -> Unit,
) {
    fun start() {
        scope.launch {
            while (isActive) {
                delay(tickMs)
                runCatching {
                    if (!isPlaying()) return@runCatching
                    if (PlaybackRules.shouldSkipOutro(positionMs(), durationMs(), skipLastMs())) {
                        onOutroReached()
                        return@runCatching
                    }
                    val target = chapterTargetMs()
                    if (target != null && positionMs() >= target) {
                        onChapterReached()
                    }
                }
            }
        }
    }
}
