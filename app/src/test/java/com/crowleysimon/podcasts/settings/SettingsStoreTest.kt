package com.crowleysimon.podcasts.settings

import android.content.Context
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.test.core.app.ApplicationProvider
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsStoreTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun newStore(name: String = "settings-test-${UUID.randomUUID()}"): SettingsStore =
        SettingsStore(createSettingsDataStore(context, scope, name))

    @Test
    fun `defaults match the spec`() = runTest {
        val store = newStore()
        assertEquals(ThemeMode.SYSTEM, store.themeMode.first())
        assertEquals(60, store.refreshIntervalMinutes.first())
        assertFalse(store.wifiOnly.first())
        assertTrue(store.notificationsEnabled.first())
        assertEquals(3, store.autoDownloadCount.first())
        assertTrue(store.autoCleanupPlayed.first())
        assertEquals(2L * 1024 * 1024 * 1024, store.storageCapBytes.first())
        assertEquals(1.0f, store.defaultSpeed.first())
        assertFalse(store.skipSilence.first())
        assertFalse(store.volumeBoost.first())
        assertEquals(10, store.skipBackSeconds.first())
        assertEquals(30, store.skipForwardSeconds.first())
        assertFalse(store.smartDownload.first())
        assertEquals(HintBarStyle.DEFAULT, store.hintBarStyle.first())
    }

    @Test
    fun `settings persist`() = runTest {
        val store = newStore()
        store.setThemeMode(ThemeMode.DARK)
        store.setRefreshIntervalMinutes(15)
        store.setWifiOnly(true)
        store.setNotificationsEnabled(false)
        store.setAutoDownloadCount(5)
        store.setAutoCleanupPlayed(false)
        store.setStorageCapBytes(500L * 1024 * 1024)
        store.setDefaultSpeed(1.5f)
        store.setSkipSilence(true)
        store.setVolumeBoost(true)
        store.setSkipBackSeconds(15)
        store.setSkipForwardSeconds(45)
        store.setSmartDownload(true)
        store.setHintBarStyle(HintBarStyle.COMPACT)

        assertEquals(ThemeMode.DARK, store.themeMode.first())
        assertEquals(15, store.refreshIntervalMinutes.first())
        assertTrue(store.wifiOnly.first())
        assertFalse(store.notificationsEnabled.first())
        assertEquals(5, store.autoDownloadCount.first())
        assertFalse(store.autoCleanupPlayed.first())
        assertEquals(500L * 1024 * 1024, store.storageCapBytes.first())
        assertEquals(1.5f, store.defaultSpeed.first())
        assertTrue(store.skipSilence.first())
        assertTrue(store.volumeBoost.first())
        assertEquals(15, store.skipBackSeconds.first())
        assertEquals(45, store.skipForwardSeconds.first())
        assertTrue(store.smartDownload.first())
        assertEquals(HintBarStyle.COMPACT, store.hintBarStyle.first())
    }

    @Test
    fun `corrupt settings file falls back to defaults`() = runTest {
        val name = "settings-test-${UUID.randomUUID()}"
        val file = context.preferencesDataStoreFile(name)
        file.parentFile?.mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3, 4, 5))

        val store = newStore(name)
        assertEquals(ThemeMode.SYSTEM, store.themeMode.first())
        assertEquals(60, store.refreshIntervalMinutes.first())
        assertEquals(3, store.autoDownloadCount.first())
    }
}
