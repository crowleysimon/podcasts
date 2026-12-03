package com.crowleysimon.podcasts.playback

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaButtonSeekTest {
    @Test
    fun nextAndSkipForwardSeekForward() {
        assertEquals(1, mediaButtonSeekDirection(KeyEvent.KEYCODE_MEDIA_NEXT))
        assertEquals(1, mediaButtonSeekDirection(KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD))
    }

    @Test
    fun previousAndSkipBackwardSeekBack() {
        assertEquals(-1, mediaButtonSeekDirection(KeyEvent.KEYCODE_MEDIA_PREVIOUS))
        assertEquals(-1, mediaButtonSeekDirection(KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD))
    }

    @Test
    fun otherMediaKeysAreNotSeeks() {
        assertNull(mediaButtonSeekDirection(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertNull(mediaButtonSeekDirection(KeyEvent.KEYCODE_MEDIA_REWIND))
        assertNull(mediaButtonSeekDirection(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD))
    }
}
