package com.crowleysimon.podcasts

import androidx.compose.material3.MaterialTheme
import com.crowleysimon.podcasts.data.PodcastEntity
import com.crowleysimon.podcasts.data.PodcastWithCounts
import com.crowleysimon.podcasts.ui.components.PodcastRow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.PodcastRowRobot

@RunWith(RobolectricTestRunner::class)
class PodcastRowTest {
    @get:Rule
    val robot = PodcastRowRobot()

    private fun podcast(errorMessage: String?) = PodcastEntity(
        id = "p1",
        title = "Show",
        author = "Author",
        descriptionHtml = null,
        imageUrl = null,
        feedUrl = "https://example.com/feed",
        siteUrl = null,
        lastFetchedAt = 1_000,
        lastResult = if (errorMessage != null) "error" else "ok",
        etag = null,
        lastModified = null,
        errorMessage = errorMessage,
        createdAt = 1_000,
        updatedAt = 1_000,
    )

    private fun setRow(errorMessage: String?) {
        robot.setContent {
            MaterialTheme {
                PodcastRow(
                    item = PodcastWithCounts(
                        podcast = podcast(errorMessage),
                        unplayedCount = 0,
                        downloadedBytes = 0,
                    ),
                    focused = false,
                    onClick = {},
                )
            }
        }
    }

    @Test
    fun refreshErrorShowsTheInlineBanner() {
        setRow("HTTP 500")

        robot.assertTextDisplayed("HTTP 500")
    }

    @Test
    fun noRefreshErrorHidesTheBanner() {
        setRow(null)

        robot.assertTextAbsent("HTTP 500")
    }
}
