package com.crowleysimon.podcasts.playback

import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackPolicyWatcherTest {
    @Test
    fun `outro fires once the position reaches the outro point`() = runTest {
        var position = 0L
        var fired = 0
        val watcher = PlaybackPolicyWatcher(
            scope = backgroundScope,
            tickMs = 500,
            isPlaying = { true },
            positionMs = { position },
            durationMs = { 100_000 },
            skipLastMs = { 10_000 },
            chapterTargetMs = { null },
            onOutroReached = {
                fired++
                position = 0
            },
            onChapterReached = {},
        )

        watcher.start()
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(0, fired)

        position = 90_000
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, fired)
    }

    @Test
    fun `chapter target fires when reached`() = runTest {
        var position = 0L
        var target: Long? = 60_000
        var fired = 0
        val watcher = PlaybackPolicyWatcher(
            scope = backgroundScope,
            tickMs = 500,
            isPlaying = { true },
            positionMs = { position },
            durationMs = { 100_000 },
            skipLastMs = { 0 },
            chapterTargetMs = { target },
            onOutroReached = {},
            onChapterReached = {
                fired++
                target = null
            },
        )

        watcher.start()
        position = 59_000
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(0, fired)

        position = 60_000
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, fired)
    }

    @Test
    fun `nothing fires while paused`() = runTest {
        var playing = false
        var skipLastMs = 10_000L
        var chapterTarget: Long? = 60_000
        var fired = 0
        val watcher = PlaybackPolicyWatcher(
            scope = backgroundScope,
            tickMs = 500,
            isPlaying = { playing },
            positionMs = { 90_000 },
            durationMs = { 100_000 },
            skipLastMs = { skipLastMs },
            chapterTargetMs = { chapterTarget },
            onOutroReached = {
                fired++
                skipLastMs = 0
                chapterTarget = null
            },
            onChapterReached = { fired++ },
        )

        watcher.start()
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(0, fired)

        playing = true
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, fired)
    }
}
