package com.crowleysimon.podcasts

import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.testing.FakeRefresher
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.work.Refresher
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class ShowRefreshRetryTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var refresher: Refresher

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            database.clearAllTables()
            val podcastId = podcasts.addPodcast(SHOW_TITLE, "https://example.com/feed", null, null, null, null)
            val podcast = database.podcastDao().getPodcast(podcastId)!!
            database.podcastDao().upsertPodcast(
                podcast.copy(lastResult = "error", errorMessage = "HTTP 500"),
            )
        }
    }

    @Test
    fun theShowErrorBannerRetriesWithOk() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }
        composeRule.waitUntilExactlyOneExists(hasText("3 Subscriptions"), timeoutMillis = 5_000)
        repeat(2) { composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) } }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntilExactlyOneExists(hasText(SHOW_TITLE), timeoutMillis = 5_000)
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntilExactlyOneExists(hasText("HTTP 500"), timeoutMillis = 5_000)

        val before = (refresher as FakeRefresher).calls
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            (refresher as FakeRefresher).calls > before
        }
    }

    private companion object {
        const val SHOW_TITLE = "Retry Show"
    }
}
