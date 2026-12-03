package com.crowleysimon.podcasts.playback

import android.media.audiofx.LoudnessEnhancer
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi

@OptIn(UnstableApi::class)
class VolumeBoostController {
    private var enhancer: LoudnessEnhancer? = null
    private var sessionId: Int = C.AUDIO_SESSION_ID_UNSET

    internal val isAttached: Boolean get() = enhancer != null

    fun update(enabled: Boolean, audioSessionId: Int) {
        if (!enabled) {
            release()
            return
        }
        attach(audioSessionId)
    }

    private fun attach(audioSessionId: Int) {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET) return
        if (audioSessionId == sessionId && enhancer != null) return
        release()
        sessionId = audioSessionId
        enhancer = LoudnessEnhancer(audioSessionId).apply {
            setTargetGain(GAIN_MB)
            enabled = true
        }
    }

    fun release() {
        enhancer?.release()
        enhancer = null
        sessionId = C.AUDIO_SESSION_ID_UNSET
    }

    private companion object {
        const val GAIN_MB = 600
    }
}
