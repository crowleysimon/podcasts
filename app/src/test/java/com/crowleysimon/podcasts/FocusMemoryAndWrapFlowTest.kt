package com.crowleysimon.podcasts

import android.view.KeyEvent
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.testing.dispatchKey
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
import com.crowleysimon.podcasts.testing.robots.FocusMemoryAndWrapFlowRobot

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
    val robot = FocusMemoryAndWrapFlowRobot()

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
        robot.runOnActivity { dispatchKey(keyCode) }
        robot.waitForIdle()
    }

    private fun openMore() {
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_STAR)
        robot.awaitExactText("1 Refresh now", timeoutMillis = 5_000)
    }

    private fun openShow() {
        openMore()
        press(KeyEvent.KEYCODE_3)
        robot.awaitExactText(SHOW_TITLE, timeoutMillis = 5_000)
        robot.clickText(SHOW_TITLE)
        robot.awaitExactText("Filter: All", timeoutMillis = 5_000)
    }

    // ------------------------------------------------------------- FC-1: wrap

    @Test
    fun upFromTheFirstMoreRowWrapsToTheLastOne() {
        openMore()

        press(KeyEvent.KEYCODE_DPAD_UP)
        press(KeyEvent.KEYCODE_DPAD_CENTER)

        // The last More row is Search; without wrap the OK would have run
        // Refresh now instead and stayed on More.
        robot.awaitExactText("Search: ", substring = true, timeoutMillis = 5_000)
        robot.assertTextAbsent("1 Refresh now")
    }

    // ----------------------------------------------------- FC-11: focus memory

    @Test
    fun theShowScreenRestoresTheSelectedEpisodeAfterBack() {
        openShow()
        robot.assertTextDisplayed(LATER_TITLE)

        // Move to the second episode (older, so second on the newest-first list).
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        press(KeyEvent.KEYCODE_BACK)
        robot.awaitExactText(SHOW_TITLE, timeoutMillis = 5_000)

        robot.clickText(SHOW_TITLE)
        robot.awaitExactText("Filter: All", timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.awaitExactText(EARLIER_TITLE, timeoutMillis = 5_000)
        robot.assertTextDisplayed(EARLIER_TITLE)
        robot.assertTextDisplayed("1 Play/Resume")
        assertTrue(
            "the restored selection must be the second episode, not the first",
            runCatching { robot.assertTextAbsent(LATER_TITLE) }.isSuccess,
        )
    }

    private companion object {
        const val SHOW_TITLE = "Focus Show"
        const val LATER_TITLE = "Later episode"
        const val EARLIER_TITLE = "Earlier episode"
    }
}
