package com.crowleysimon.podcasts

import android.view.KeyEvent
import com.crowleysimon.podcasts.testing.robots.RobotKey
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
import com.crowleysimon.podcasts.testing.robots.ShowRefreshRetryRobot

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class ShowRefreshRetryTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val robot = ShowRefreshRetryRobot()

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
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
        robot.dispatchKey(KeyEvent.KEYCODE_STAR)
        robot.awaitExactText("3 Subscriptions", timeoutMillis = 5_000)
        repeat(2) { robot.pressDirectionDown() }
        robot.pressDirectionCenter()
        robot.awaitExactText(SHOW_TITLE, timeoutMillis = 5_000)
        robot.pressDirectionCenter()
        robot.awaitExactText("HTTP 500", timeoutMillis = 5_000)

        val before = (refresher as FakeRefresher).calls
        robot.pressDirectionDown()
        robot.pressDirectionCenter()

        robot.waitUntil(timeoutMillis = 5_000) {
            (refresher as FakeRefresher).calls > before
        }
    }

    private companion object {
        const val SHOW_TITLE = "Retry Show"
    }
}
