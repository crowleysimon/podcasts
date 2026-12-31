package com.crowleysimon.podcasts

import androidx.compose.ui.test.hasText
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.testing.FakeRefresher
import com.crowleysimon.podcasts.testing.robots.PodcastsAppRobot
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
    val app = PodcastsAppRobot()

    private val composeRule get() = app.composeRule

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
        app.home.awaitLoaded()
        app.openMore()
        repeat(2) { app.dpadDown() }
        app.dpadCenter()
        composeRule.waitUntilExactlyOneExists(hasText(SHOW_TITLE), timeoutMillis = 5_000)
        app.dpadCenter()
        composeRule.waitUntilExactlyOneExists(hasText("HTTP 500"), timeoutMillis = 5_000)

        val before = (refresher as FakeRefresher).calls
        app.dpadDown()
        app.dpadCenter()

        app.await {
            (refresher as FakeRefresher).calls > before
        }
    }

    private companion object {
        const val SHOW_TITLE = "Retry Show"
    }
}
