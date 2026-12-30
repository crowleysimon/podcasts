package com.crowleysimon.podcasts

import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.testing.robots.PodcastsAppRobot
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The family focus contracts beyond Home: list wrap at the ends (FC-1) and the
 * per-screen focus restoration `Screen.saveKey()` exists for (FC-11).
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class FocusMemoryAndWrapFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val app = PodcastsAppRobot()

    private val composeRule get() = app.composeRule

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var database: PodcastsDatabase

    private var podcastId: String = ""

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            database.clearAllTables()
            podcastId = podcasts.addPodcast(
                SHOW_TITLE,
                "https://example.com/feed",
                null,
                null,
                null,
                null,
            )
            seedEpisode("later", LATER_TITLE, publishedAt = 2_000)
            seedEpisode("earlier", EARLIER_TITLE, publishedAt = 1_000)
        }
    }

    private suspend fun seedEpisode(id: String, title: String, publishedAt: Long) {
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = id,
                    podcastId = podcastId,
                    guid = id,
                    title = title,
                    descriptionHtml = null,
                    link = null,
                    audioUrl = "https://example.com/$id.mp3",
                    audioLengthBytes = null,
                    audioMimeType = "audio/mpeg",
                    durationSeconds = 600,
                    publishedAt = publishedAt,
                    imageUrl = null,
                    seasonNumber = null,
                    episodeNumber = null,
                    chaptersUrl = null,
                    played = false,
                    playedAt = null,
                    playbackPositionMs = 0,
                    lastPlayedAt = null,
                    speedOverride = null,
                    downloadState = "NONE",
                    downloadPath = null,
                    downloadedBytes = 0,
                    downloadTotalBytes = null,
                    downloadError = null,
                    firstSeenAt = 1_000,
                    updatedAt = 1_000,
                ),
            ),
        )
    }

    private fun press(keyCode: Int) {
        app.pressKey(keyCode)
        app.waitForIdle()
    }

    private fun openMore() {
        app.home.awaitLoaded()
        app.openMore()
    }

    private fun openShow() {
        openMore()
        press(KeyEvent.KEYCODE_3)
        composeRule.waitUntilExactlyOneExists(hasText(SHOW_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText(SHOW_TITLE).performClick()
        app.show.awaitShown()
    }

    // ------------------------------------------------------------- FC-1: wrap

    @Test
    fun upFromTheFirstMoreRowWrapsToTheLastOne() {
        openMore()

        press(KeyEvent.KEYCODE_DPAD_UP)
        press(KeyEvent.KEYCODE_DPAD_CENTER)

        // The last More row is Search; without wrap the OK would have run
        // Refresh now instead and stayed on More.
        composeRule.waitUntilExactlyOneExists(hasText("Search: ", substring = true), timeoutMillis = 5_000)
        composeRule.onNodeWithText("1 Refresh now").assertDoesNotExist()
    }

    // ----------------------------------------------------- FC-11: focus memory

    @Test
    fun theShowScreenRestoresTheSelectedEpisodeAfterBack() {
        openShow()
        composeRule.onNodeWithText(LATER_TITLE).assertIsDisplayed()

        // Move to the second episode (older, so second on the newest-first list).
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_BACK)
        composeRule.waitUntilExactlyOneExists(hasText(SHOW_TITLE), timeoutMillis = 5_000)

        composeRule.onNodeWithText(SHOW_TITLE).performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Filter: All"), timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_DPAD_CENTER)
        composeRule.waitUntilExactlyOneExists(hasText(EARLIER_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText(EARLIER_TITLE).assertIsDisplayed()
        composeRule.onNodeWithText("1 Play/Resume").assertIsDisplayed()
        assertTrue(
            "the restored selection must be the second episode, not the first",
            runCatching { composeRule.onNodeWithText(LATER_TITLE).assertDoesNotExist() }.isSuccess,
        )
    }

    private companion object {
        const val SHOW_TITLE = "Focus Show"
        const val LATER_TITLE = "Later episode"
        const val EARLIER_TITLE = "Earlier episode"
    }
}
