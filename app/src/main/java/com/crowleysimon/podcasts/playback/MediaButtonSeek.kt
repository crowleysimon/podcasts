package com.crowleysimon.podcasts.playback

import android.view.KeyEvent

/** +1 = seek forward, -1 = seek back, null = not a next/previous key. */
internal fun mediaButtonSeekDirection(keyCode: Int): Int? = when (keyCode) {
    KeyEvent.KEYCODE_MEDIA_NEXT,
    KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD -> 1

    KeyEvent.KEYCODE_MEDIA_PREVIOUS,
    KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD -> -1

    else -> null
}
