package com.crowleysimon.podcasts

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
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
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun offHintBarStaysHiddenBeforeAndAfterFirstEmission() {
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Play/Pause").assertDoesNotExist()

        dataStore.emit(HintBarStyle.OFF)
        composeRule.waitForIdle()

        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Play/Pause").assertDoesNotExist()

        // Liveness: the hidden bar above must be the OFF value, not a bar that
        // never reacts to the store. The same settled screen shows it on DEFAULT.
        dataStore.emit(HintBarStyle.DEFAULT)
        composeRule.waitUntilExactlyOneExists(hasText("Play/Pause"), timeoutMillis = 5_000)
    }

    @Test
    fun defaultHintBarAppearsAfterFirstEmission() {
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Play/Pause").assertDoesNotExist()

        dataStore.emit(HintBarStyle.DEFAULT)

        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.waitUntilExactlyOneExists(hasText("Play/Pause"), timeoutMillis = 5_000)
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
