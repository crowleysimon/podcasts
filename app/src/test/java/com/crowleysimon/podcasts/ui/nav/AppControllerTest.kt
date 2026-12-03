package com.crowleysimon.podcasts.ui.nav

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppControllerTest {
    @Test
    fun poundOpensNowPlayingFromHome() {
        val navigator = Navigator()
        val controller = AppController(navigator)

        assertTrue(controller.handleKey(HardwareKey.Pound))

        assertEquals(Screen.NowPlaying, navigator.current)
    }

    @Test
    fun poundOpensNowPlayingFromAnotherScreen() {
        val navigator = Navigator()
        val controller = AppController(navigator)
        navigator.push(Screen.More)

        assertTrue(controller.handleKey(HardwareKey.Pound))

        assertEquals(Screen.NowPlaying, navigator.current)
    }

    @Test
    fun poundClosesNowPlayingWhenItIsOpen() {
        val navigator = Navigator()
        val controller = AppController(navigator)
        navigator.push(Screen.NowPlaying)

        assertTrue(controller.handleKey(HardwareKey.Pound))

        assertEquals(Screen.Home, navigator.current)
    }
}
