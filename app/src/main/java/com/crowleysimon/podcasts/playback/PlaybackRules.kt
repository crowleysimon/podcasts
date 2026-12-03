package com.crowleysimon.podcasts.playback

object PlaybackRules {
    const val RESUME_EDGE_MS = 5_000L
    const val PLAYED_EDGE_MS = 30_000L

    fun resumePositionMs(positionMs: Long, durationMs: Long): Long {
        if (positionMs < RESUME_EDGE_MS) return 0
        if (positionMs > durationMs - RESUME_EDGE_MS) return 0
        return positionMs
    }

    fun shouldMarkPlayed(positionMs: Long, durationMs: Long): Boolean =
        durationMs > 0 && positionMs >= durationMs - PLAYED_EDGE_MS

    fun skipIntroTargetMs(startMs: Long, skipFirstMs: Long): Long =
        if (skipFirstMs > 0 && startMs < skipFirstMs) skipFirstMs else startMs

    fun shouldSkipOutro(positionMs: Long, durationMs: Long, skipLastMs: Long): Boolean =
        durationMs > 0 && skipLastMs > 0 && positionMs >= durationMs - skipLastMs

    fun pausesAtOutro(state: SleepTimerState?, chapterTargetMs: Long?): Boolean =
        state is SleepTimerState.EndOfEpisode ||
            (state is SleepTimerState.Chapters && chapterTargetMs == null)

    fun chapterSleepTargetMs(
        positionMs: Long,
        chapterStarts: List<Long>,
        chapterCount: Int,
    ): Long? {
        if (chapterCount <= 0) return null
        return chapterStarts.filter { it > positionMs }.getOrNull(chapterCount - 1)
    }
}
