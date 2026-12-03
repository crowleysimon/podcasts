package com.crowleysimon.podcasts.ui.format

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** A Clock whose instant can be moved, so a ticker can be observed over time. */
private class MutableClock(private var millis: Long) : Clock() {
    fun set(value: Long) {
        millis = value
    }

    override fun getZone(): ZoneId = ZoneId.of("UTC")
    override fun withZone(zone: ZoneId?): Clock = this
    override fun instant(): Instant = Instant.ofEpochMilli(millis)
    override fun millis(): Long = millis
}

@OptIn(ExperimentalCoroutinesApi::class)
class TickerTest {
    @Test
    fun `the ticker emits immediately and again after each interval`() = runTest {
        val clock = MutableClock(1_000L)
        val emissions = mutableListOf<Long>()
        val job = launch { nowTicker(clock, 60_000L).collect { emissions += it } }
        runCurrent()
        assertEquals(listOf(1_000L), emissions)

        clock.set(61_000L)
        advanceTimeBy(60_000L)
        runCurrent()

        assertEquals(listOf(1_000L, 61_000L), emissions)
        job.cancel()
    }

    @Test
    fun `the ticker reads the clock rather than the system`() = runTest {
        // Pins the s3-injected-clock rule: the ticker has no way to reach
        // System.currentTimeMillis, it can only read the Clock it is given.
        val clock = MutableClock(42L)
        val emissions = mutableListOf<Long>()
        val job = launch { nowTicker(clock, 60_000L).collect { emissions += it } }
        runCurrent()
        assertEquals(listOf(42L), emissions)
        job.cancel()
    }
}
