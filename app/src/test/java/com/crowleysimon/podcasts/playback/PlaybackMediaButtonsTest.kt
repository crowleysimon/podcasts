package com.crowleysimon.podcasts.playback

import androidx.media3.common.Player
import androidx.media3.session.CommandButton
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackMediaButtonsTest {
    @Test
    fun `notification preferences follow the configured skip values`() {
        val buttons = playbackMediaButtonPreferences(backSeconds = 10, forwardSeconds = 30)

        assertEquals(
            listOf(Player.COMMAND_SEEK_BACK, Player.COMMAND_SEEK_FORWARD),
            buttons.map { it.playerCommand },
        )
        assertEquals(
            listOf(CommandButton.ICON_SKIP_BACK_10, CommandButton.ICON_SKIP_FORWARD_30),
            buttons.map { it.icon },
        )
    }

    @Test
    fun `values without a matching icon fall back to the generic icon`() {
        val buttons = playbackMediaButtonPreferences(backSeconds = 60, forwardSeconds = 60)

        assertEquals(
            listOf(CommandButton.ICON_SKIP_BACK, CommandButton.ICON_SKIP_FORWARD),
            buttons.map { it.icon },
        )
    }
}
