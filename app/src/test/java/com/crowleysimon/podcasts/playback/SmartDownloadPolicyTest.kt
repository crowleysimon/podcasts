package com.crowleysimon.podcasts.playback

import com.crowleysimon.podcasts.data.DownloadState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartDownloadPolicyTest {
    private fun shouldRequest(
        enabled: Boolean = true,
        positionMs: Long = 30_000,
        alreadyRequested: Boolean = false,
        downloadState: String = DownloadState.NONE.name,
        played: Boolean = false,
    ) = SmartDownloadPolicy.shouldRequest(
        enabled = enabled,
        positionMs = positionMs,
        alreadyRequested = alreadyRequested,
        downloadState = downloadState,
        played = played,
    )

    @Test
    fun `requests at the threshold`() {
        assertFalse(shouldRequest(positionMs = 29_999))
        assertTrue(shouldRequest(positionMs = 30_000))
    }

    @Test
    fun `never requests while disabled`() {
        assertFalse(shouldRequest(enabled = false))
    }

    @Test
    fun `never requests twice in a session`() {
        assertFalse(shouldRequest(alreadyRequested = true))
    }

    @Test
    fun `only requests episodes with no download`() {
        assertTrue(shouldRequest(downloadState = DownloadState.NONE.name))
        assertFalse(shouldRequest(downloadState = DownloadState.QUEUED.name))
        assertFalse(shouldRequest(downloadState = DownloadState.DOWNLOADING.name))
        assertFalse(shouldRequest(downloadState = DownloadState.DOWNLOADED.name))
        assertFalse(shouldRequest(downloadState = DownloadState.FAILED.name))
    }

    @Test
    fun `does not request played episodes`() {
        assertFalse(shouldRequest(played = true))
    }

    @Test
    fun `limits block metered listening when wi-fi only is on`() {
        assertFalse(
            SmartDownloadPolicy.limitsAllow(wifiOnly = true, unmetered = false, storageCapPaused = false),
        )
        assertTrue(
            SmartDownloadPolicy.limitsAllow(wifiOnly = true, unmetered = true, storageCapPaused = false),
        )
    }

    @Test
    fun `limits allow metered listening when wi-fi only is off`() {
        assertTrue(
            SmartDownloadPolicy.limitsAllow(wifiOnly = false, unmetered = false, storageCapPaused = false),
        )
    }

    @Test
    fun `the storage cap blocks the request`() {
        assertFalse(
            SmartDownloadPolicy.limitsAllow(wifiOnly = false, unmetered = true, storageCapPaused = true),
        )
    }
}
