package com.crowleysimon.podcasts

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.crowleysimon.podcasts.di.TestSettingsModule
import com.crowleysimon.podcasts.settings.HintBarStyle
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.crowleysimon.podcasts.testing.robots.HintBarColdStartRobot

/**
 * A cold start reads the hint-bar preference asynchronously. If the activity
 * starts from `DEFAULT`, a stored `OFF` still flashes the full bar over the
 * first frame. These tests hold the first DataStore emission until the activity
 * has composed, then release it.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class HintBarColdStartTest {
    private val dataStore = DelayedPreferencesDataStore()

    @get:Rule(order = 0)
    val delayedSettings = object : ExternalResource() {
        override fun before() {
            TestSettingsModule.dataStoreOverride = dataStore
        }

        override fun after() {
            TestSettingsModule.dataStoreOverride = null
        }
    }

    @get:Rule(order = 1)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 2)
    val robot = HintBarColdStartRobot()

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun offHintBarStaysHiddenBeforeAndAfterFirstEmission() {
        robot.waitForIdle()
        robot.assertTextAbsent("Play/Pause")

        dataStore.emit(HintBarStyle.OFF)
        robot.waitForIdle()

        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
        robot.assertTextAbsent("Play/Pause")

        // Liveness: the hidden bar above must be the OFF value, not a bar that
        // never reacts to the store. The same settled screen shows it on DEFAULT.
        dataStore.emit(HintBarStyle.DEFAULT)
        robot.awaitExactText("Play/Pause", timeoutMillis = 5_000)
    }

    @Test
    fun defaultHintBarAppearsAfterFirstEmission() {
        robot.waitForIdle()
        robot.assertTextAbsent("Play/Pause")

        dataStore.emit(HintBarStyle.DEFAULT)

        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
        robot.awaitExactText("Play/Pause", timeoutMillis = 5_000)
    }

    private class DelayedPreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow<Preferences?>(null)
        private val writeLock = Mutex()

        override val data: Flow<Preferences> = state.filterNotNull()

        fun emit(style: HintBarStyle) {
            state.value = preferencesOf(KEY_HINT_BAR_STYLE to style.name)
        }

        override suspend fun updateData(
            transform: suspend (t: Preferences) -> Preferences,
        ): Preferences = writeLock.withLock {
            val updated = transform(state.value ?: preferencesOf())
            state.value = updated
            updated
        }

        private companion object {
            val KEY_HINT_BAR_STYLE = stringPreferencesKey("hintBarStyle")
        }
    }
}
