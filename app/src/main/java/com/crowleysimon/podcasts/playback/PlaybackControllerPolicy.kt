package com.crowleysimon.podcasts.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession

/** Application-specific capabilities; standard transport commands remain a Media3 concern. */
data class ControllerCapabilities(
    val library: Boolean,
    val customCommands: Boolean,
    val queueMutations: Boolean,
)

@OptIn(UnstableApi::class)
class PlaybackControllerPolicy(private val applicationPackage: String) {
    fun capabilities(controller: MediaSession.ControllerInfo): ControllerCapabilities = when {
        controller.packageName == applicationPackage -> OWN_APP
        // Media3 establishes this from the platform's trusted-controller rules. Keeping
        // this independent of an OEM package allowlist preserves automotive integrations.
        controller.isTrusted -> TRUSTED_CONTROLLER
        else -> UNTRUSTED_CONTROLLER
    }

    companion object {
        val OWN_APP = ControllerCapabilities(
            library = true,
            customCommands = true,
            queueMutations = true,
        )
        val TRUSTED_CONTROLLER = ControllerCapabilities(
            library = true,
            customCommands = false,
            queueMutations = true,
        )
        val UNTRUSTED_CONTROLLER = ControllerCapabilities(
            library = false,
            customCommands = false,
            queueMutations = false,
        )
    }
}
