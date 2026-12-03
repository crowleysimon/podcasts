package com.crowleysimon.podcasts.playback

data class PlayerState(
    val currentEpisodeId: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val bufferedMs: Long = 0,
    val speed: Float = 1.0f,
    val queueIndex: Int = 0,
    val sleepTimerRemainingMs: Long? = null,
    val sleepTimerEndOfEpisode: Boolean = false,
    val sleepTimerPreset: SleepTimerPreset = SleepTimerPreset.OFF,
) {
    companion object {
        val Empty = PlayerState()
    }
}
