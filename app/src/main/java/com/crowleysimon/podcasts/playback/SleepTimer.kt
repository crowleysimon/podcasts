package com.crowleysimon.podcasts.playback

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

enum class SleepTimerPreset(val label: String, val minutes: Int?, val chapterCount: Int = 0) {
    FIVE("5 min", 5),
    TEN("10 min", 10),
    FIFTEEN("15 min", 15),
    THIRTY("30 min", 30),
    FORTY_FIVE("45 min", 45),
    SIXTY("60 min", 60),
    CHAPTER_ONE("In 1 chapter", null, 1),
    CHAPTER_THREE("In 3 chapters", null, 3),
    CHAPTER_FIVE("In 5 chapters", null, 5),
    END_OF_EPISODE("End of episode", null),
    OFF("Off", 0);

    companion object {
        fun fromName(name: String?): SleepTimerPreset =
            entries.firstOrNull { it.name == name } ?: OFF
    }
}

sealed interface SleepTimerState {
    data object Off : SleepTimerState
    data class Countdown(val remainingMs: Long, val preset: SleepTimerPreset) : SleepTimerState
    data class Chapters(val preset: SleepTimerPreset) : SleepTimerState
    data object EndOfEpisode : SleepTimerState
}

class SleepTimer(
    private val scope: CoroutineScope,
    private val onMinuteExpired: () -> Unit,
    private val onEndOfEpisodeChanged: (Boolean) -> Unit,
) {
    private val _state = MutableStateFlow<SleepTimerState>(SleepTimerState.Off)
    val state: StateFlow<SleepTimerState> = _state
    private var job: Job? = null

    fun set(preset: SleepTimerPreset) {
        job?.cancel()
        job = null
        when {
            preset == SleepTimerPreset.OFF -> {
                onEndOfEpisodeChanged(false)
                _state.value = SleepTimerState.Off
            }

            preset == SleepTimerPreset.END_OF_EPISODE -> {
                onEndOfEpisodeChanged(true)
                _state.value = SleepTimerState.EndOfEpisode
            }

            preset.chapterCount > 0 -> {
                onEndOfEpisodeChanged(false)
                _state.value = SleepTimerState.Chapters(preset)
            }

            else -> {
                onEndOfEpisodeChanged(false)
                startCountdown((preset.minutes ?: 0) * 60_000L, preset)
            }
        }
    }

    fun extend(minutes: Int) {
        val state = _state.value
        if (state !is SleepTimerState.Countdown || minutes <= 0) return
        job?.cancel()
        startCountdown(state.remainingMs + minutes * 60_000L, state.preset)
    }

    private fun startCountdown(totalMs: Long, preset: SleepTimerPreset) {
        _state.value = SleepTimerState.Countdown(totalMs, preset)
        job = scope.launch {
            var remaining = totalMs
            while (remaining > 0) {
                delay(1_000)
                remaining -= 1_000
                if (remaining <= 0) {
                    _state.value = SleepTimerState.Off
                    onMinuteExpired()
                    break
                }
                _state.value = SleepTimerState.Countdown(remaining, preset)
            }
        }
    }

    fun clearIfAtEnd() {
        val state = _state.value
        if (state is SleepTimerState.EndOfEpisode || state is SleepTimerState.Chapters) {
            set(SleepTimerPreset.OFF)
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        onEndOfEpisodeChanged(false)
        _state.value = SleepTimerState.Off
    }

    companion object {
        const val ACTION_SET_SLEEP_TIMER = "com.crowleysimon.podcasts.SET_SLEEP_TIMER"
        const val ACTION_GET_SLEEP_TIMER = "com.crowleysimon.podcasts.GET_SLEEP_TIMER"
        const val ACTION_EXTEND_SLEEP_TIMER = "com.crowleysimon.podcasts.EXTEND_SLEEP_TIMER"
        const val KEY_SLEEP_EXTEND_MINUTES = "sleepExtendMinutes"
        const val ACTION_SLEEP_TIMER_STATE = "com.crowleysimon.podcasts.SLEEP_TIMER_STATE"
        const val KEY_SLEEP_PRESET = "sleepPreset"
        const val KEY_SLEEP_REMAINING_MS = "sleepRemainingMs"
        const val KEY_SLEEP_END_OF_EPISODE = "sleepEndOfEpisode"
    }
}
