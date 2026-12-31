package com.crowleysimon.podcasts.playback

import android.os.Bundle
import androidx.media3.session.MediaSession
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackControllerPolicyTest {
    private val policy = PlaybackControllerPolicy("com.example.podcasts")

    @Test
    fun `own app receives the complete application contract`() {
        assertEquals(
            PlaybackControllerPolicy.OWN_APP,
            policy.capabilities(controller("com.example.podcasts", trusted = false)),
        )
    }

    @Test
    fun `trusted system or automotive controller keeps library and queue but not app custom commands`() {
        val capabilities = policy.capabilities(controller("oem.automotive.media", trusted = true))

        assertEquals(PlaybackControllerPolicy.TRUSTED_CONTROLLER, capabilities)
    }

    @Test
    fun `untrusted caller receives no library custom or queue capabilities`() {
        assertEquals(
            PlaybackControllerPolicy.UNTRUSTED_CONTROLLER,
            policy.capabilities(controller("untrusted.remote.control", trusted = false)),
        )
    }

    companion object {
        fun controller(packageName: String, trusted: Boolean): MediaSession.ControllerInfo =
            MediaSession.ControllerInfo.createTestOnlyControllerInfo(
                packageName,
                1_000,
                0,
                0,
                0,
                trusted,
                Bundle.EMPTY,
                true,
            )
    }
}
