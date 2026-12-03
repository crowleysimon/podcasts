package com.crowleysimon.podcasts.playback

import androidx.media3.common.C
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class VolumeBoostControllerTest {
    @Test
    fun `disabling releases the enhancer and re-enabling attaches a new one`() {
        val controller = VolumeBoostController()

        controller.update(enabled = true, audioSessionId = 42)
        assertTrue(controller.isAttached)

        controller.update(enabled = false, audioSessionId = 42)
        assertFalse(controller.isAttached)

        controller.update(enabled = true, audioSessionId = 42)
        assertTrue(controller.isAttached)

        controller.release()
        assertFalse(controller.isAttached)
    }

    @Test
    fun `enabling before an audio session exists attaches nothing`() {
        val controller = VolumeBoostController()

        controller.update(enabled = true, audioSessionId = C.AUDIO_SESSION_ID_UNSET)

        assertFalse(controller.isAttached)
    }
}
