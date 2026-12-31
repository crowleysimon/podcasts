package com.crowleysimon.podcasts.playback

import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class PlaybackReconnectionFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val playbackRule = com.crowleysimon.podcasts.testing.PlaybackServiceRule()

    @Inject
    lateinit var connection: PlaybackConnection

    @Before
    fun setUp() {
        hiltRule.inject()
        playbackRule.registerService()
        connection.connect()
        check(playbackRule.pumpUntil { playbackRule.withController(connection) { true } == true })
    }

    @After
    fun tearDown() {
        playbackRule.releaseConnection(connection)
    }

    @Test
    fun disconnectAfterSuccessClearsStateAndALaterCommandReconnects() {
        assertTrue(playbackRule.withController(connection) { it.isConnected } == true)

        playbackRule.destroyService()
        check(playbackRule.pumpUntil { connection.state.value == PlayerState.Empty })
        playbackRule.registerService()

        assertTrue(playbackRule.withController(connection) { true } == true)
        assertTrue(playbackRule.withController(connection) { it.isConnected } == true)
    }

    @Test
    fun stoppedServiceCanBeRecreatedForALaterCommand() {
        playbackRule.onTaskRemoved()
        check(playbackRule.pumpUntil { playbackRule.isStoppedBySelf() })

        playbackRule.destroyService()
        playbackRule.registerService()

        assertTrue(playbackRule.withController(connection) { true } == true)
        assertEquals(PlayerState.Empty, connection.state.value)
    }
}
