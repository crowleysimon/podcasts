package com.crowleysimon.podcasts.downloads

import kotlinx.coroutines.delay
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadGateTest {
    @Test
    fun `at most two downloads run at once`() = runTest {
        val gate = DownloadGate()
        var active = 0
        var maxActive = 0
        val jobs = (1..4).map {
            launch {
                gate.withPermit {
                    active++
                    maxActive = maxOf(maxActive, active)
                    delay(100)
                    active--
                }
            }
        }

        jobs.joinAll()

        assertEquals(2, maxActive)
        assertEquals(0, active)
    }
}
