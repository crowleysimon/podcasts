package com.crowleysimon.podcasts

import android.view.KeyEvent
import androidx.compose.ui.unit.dp
import com.crowleysimon.podcasts.testing.robots.RobotKey
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.testing.FakeRefresher
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.work.Refresher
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
import com.crowleysimon.podcasts.testing.robots.HomeFlowRobot

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class HomeFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val robot = HomeFlowRobot()

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var queue: QueueRepository

    @Inject
    lateinit var refresher: Refresher

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            database.clearAllTables()
            podcasts.addPodcast(
                title = SHOW_TITLE,
                feedUrl = "https://example.com/feed.xml",
                siteUrl = "https://example.com",
                descriptionHtml = null,
                author = "Author",
                imageUrl = null,
            )
            seedEpisode(EPISODE_ID, EPISODE_TITLE, publishedAt = 1_000)
        }
    }

    private suspend fun seedEpisode(
        id: String,
        title: String,
        positionMs: Long = 0,
        lastPlayedAt: Long? = null,
        publishedAt: Long,
    ) {
        val podcastId = database.podcastDao().activePodcasts().first().id
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = id,
                    podcastId = podcastId,
                    guid = id,
                    title = title,
                    descriptionHtml = "<p>Show notes</p>",
                    link = null,
                    audioUrl = "https://example.com/$id.mp3",
                    audioLengthBytes = null,
                    audioMimeType = null,
                    durationSeconds = 600,
                    publishedAt = publishedAt,
                    imageUrl = null,
                    seasonNumber = null,
                    episodeNumber = null,
                    chaptersUrl = null,
                    played = false,
                    playedAt = null,
                    playbackPositionMs = positionMs,
                    lastPlayedAt = lastPlayedAt,
                    speedOverride = null,
                    downloadState = DownloadState.NONE.name,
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

    @Test
    fun dpadOpensEpisode() {
        robot.assertTextDisplayed("Podcasts")
        robot.awaitExactText(EPISODE_TITLE, timeoutMillis = 5_000)

        robot.pressDirectionDown()
        robot.pressDirectionCenter()

        robot.awaitAbsentText("Podcasts", timeoutMillis = 5_000)
        robot.assertTextDisplayed(EPISODE_TITLE)
        robot.assertTextDisplayed(SHOW_TITLE, substring = true)
    }

    @Test
    fun poundOpensTheEmptyPlayerWhenNothingIsPlaying() {
        robot.assertTextDisplayed("Podcasts")
        robot.dispatchKey(KeyEvent.KEYCODE_POUND)

        robot.awaitExactText("Now Playing", timeoutMillis = 5_000)
        robot.assertTextDisplayed("Nothing is playing")

        robot.dispatchKey(KeyEvent.KEYCODE_POUND)
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
        robot.assertTextDisplayed("Podcasts")
    }

    @Test
    fun moreOpensSearch() {
        robot.assertTextDisplayed("Podcasts")
        robot.dispatchKey(KeyEvent.KEYCODE_STAR)

        robot.awaitAbsentText("Podcasts", timeoutMillis = 5_000)
        robot.clickText("9 Search")

        robot.awaitExactText("Search: ", substring = true, timeoutMillis = 5_000,)
        robot.assertTextDisplayed("Search: ", substring = true)
    }

    @Test
    fun starOpensMore() {
        robot.assertTextDisplayed("Podcasts")
        robot.dispatchKey(KeyEvent.KEYCODE_STAR)

        robot.awaitAbsentText("Podcasts", timeoutMillis = 5_000)
        robot.assertTextDisplayed("More")
    }

    @Test
    fun rightSwitchesToNewReleases() {
        seedInProgressEpisode()
        robot.awaitExactText(IN_PROGRESS_TITLE, timeoutMillis = 5_000)
        robot.assertTextAbsent(EPISODE_TITLE)

        robot.pressDirectionRight()

        robot.awaitExactText(EPISODE_TITLE, timeoutMillis = 5_000)
        robot.assertTextSelected("New releases")
    }

    @Test
    fun leftReturnsToInProgress() {
        seedInProgressEpisode()
        robot.awaitExactText(IN_PROGRESS_TITLE, timeoutMillis = 5_000)

        robot.pressDirectionRight()
        robot.awaitExactText(EPISODE_TITLE, timeoutMillis = 5_000)
        robot.pressDirectionLeft()

        robot.awaitAbsentText(EPISODE_TITLE, timeoutMillis = 5_000)
        robot.assertTextDisplayed(IN_PROGRESS_TITLE)
        robot.assertTextSelected("In progress")
    }

    @Test
    fun tappingATabSwitchesLists() {
        seedInProgressEpisode()
        robot.awaitExactText(IN_PROGRESS_TITLE, timeoutMillis = 5_000)

        robot.clickText("New releases")

        robot.awaitExactText(EPISODE_TITLE, timeoutMillis = 5_000)
        robot.assertTextSelected("New releases")
    }

    @Test
    fun emptyInProgressTabShowsItsMessage() {
        robot.awaitExactText(EPISODE_TITLE, timeoutMillis = 5_000)

        robot.pressDirectionLeft()

        robot.awaitExactText("Nothing in progress — episodes you start show up here", timeoutMillis = 5_000,)
        robot.assertTextDisplayed("Press ► for New releases")
    }

    @Test
    fun emptyListsHideThePrimaryHintAndRestoreItWithRows() {
        runBlocking { database.clearAllTables() }
        robot.awaitExactText("No podcasts yet — open More to search or add a feed URL", timeoutMillis = 5_000,)
        // Fresh install: there is nothing to open, so OK must not promise an action.
        robot.assertTagAbsent("hint-OK")
        robot.assertTextAbsent("Open")
        robot.assertTextDisplayed("Player")
        robot.assertTextDisplayed("More")

        runBlocking {
            podcasts.addPodcast(
                title = SHOW_TITLE,
                feedUrl = "https://example.com/feed.xml",
                siteUrl = "https://example.com",
                descriptionHtml = null,
                author = "Author",
                imageUrl = null,
            )
            seedEpisode(EPISODE_ID, EPISODE_TITLE, publishedAt = 1_000)
        }
        robot.awaitExactText(EPISODE_TITLE, timeoutMillis = 5_000)
        // A row exists again, so OK Open is a real action.
        robot.assertTagExists("hint-OK")
        robot.assertTextDisplayed("Open")
        robot.assertTextDisplayed("More")

        robot.pressDirectionLeft()
        robot.awaitExactText("Nothing in progress — episodes you start show up here", timeoutMillis = 5_000,)
        // The empty tab offers the tab switch that actually works, not a dead OK.
        robot.assertTagAbsent("hint-OK")
        robot.assertTagExists("hint-►")
        robot.assertTextAbsent("Open")
        robot.assertTextDisplayed("More")

        robot.pressDirectionRight()
        robot.awaitExactText(EPISODE_TITLE, timeoutMillis = 5_000)
        robot.assertTagExists("hint-OK")

        robot.dispatchKey(KeyEvent.KEYCODE_STAR)
        robot.awaitExactText("2 Queue", timeoutMillis = 5_000)
        robot.clickText("2 Queue")
        robot.awaitExactText("Queue is empty — use Add to queue on an episode", timeoutMillis = 5_000,)
        robot.waitForIdle()
        // An empty queue has nothing to choose.
        robot.assertTagAbsent("hint-OK")
        robot.assertTextAbsent("Choose")
        robot.assertTextDisplayed("Player")
        robot.assertTextDisplayed("More")

        runBlocking { queue.enqueue(EPISODE_ID) }
        robot.awaitExactText(EPISODE_TITLE, timeoutMillis = 5_000)
        robot.assertTagExists("hint-OK")
        robot.assertTextDisplayed("Choose")
        robot.assertTextDisplayed("Player")
        robot.assertTextDisplayed("More")
    }

    @Test
    fun oneRowTabsDoNotShowTheHint() {
        seedInProgressEpisode()
        robot.awaitExactText(IN_PROGRESS_TITLE, timeoutMillis = 5_000)
        robot.assertTextSelected("In progress")

        robot.assertTextAbsent("Press ► for New releases")
    }

    @Test
    fun defaultTabIsNewReleasesWhenNothingIsInProgress() {
        robot.awaitExactText(EPISODE_TITLE, timeoutMillis = 5_000)

        robot.assertTextSelected("New releases")
        robot.assertTextNotSelected("In progress")
    }

    @Test
    fun theRefreshBannerRetriesFromTheList() {
        runBlocking {
            val podcast = database.podcastDao().activePodcasts().first()
            database.podcastDao().upsertPodcast(podcast.copy(lastResult = "error"))
        }
        robot.awaitExactText("Some shows failed to refresh — OK to retry", timeoutMillis = 5_000,)
        val before = (refresher as FakeRefresher).calls

        robot.assertTagFocused("home-list")
        robot.pressDirectionUp()
        robot.assertTextFocused("Some shows failed to refresh — OK to retry")
        robot.pressDirectionCenter()

        robot.waitUntil(timeoutMillis = 5_000) {
            (refresher as FakeRefresher).calls > before
        }
    }

    @Test
    fun downWrapsFromTheLastRowToTheFirst() {
        seedNewestEpisode()
        robot.awaitExactText(NEWEST_TITLE, timeoutMillis = 5_000)

        robot.pressDirectionDown()
        robot.pressDirectionDown()
        robot.pressDirectionCenter()

        robot.awaitAbsentText("Podcasts", timeoutMillis = 5_000)
        robot.assertTextDisplayed(NEWEST_TITLE)
    }

    @Test
    fun upWrapsFromTheFirstRowToTheLast() {
        seedNewestEpisode()
        robot.awaitExactText(NEWEST_TITLE, timeoutMillis = 5_000)

        robot.pressDirectionUp()
        robot.pressDirectionCenter()

        robot.awaitAbsentText("Podcasts", timeoutMillis = 5_000)
        robot.assertTextDisplayed(EPISODE_TITLE)
    }

    @Test
    fun moreRestoresTheShortcutRowAfterBack() {
        robot.awaitExactText("Podcasts", timeoutMillis = 5_000)
        robot.dispatchKey(KeyEvent.KEYCODE_STAR)
        robot.awaitExactText("4 Downloads", timeoutMillis = 5_000)

        robot.runOnActivity { dispatchKey(KeyEvent.KEYCODE_4) }
        robot.awaitExactText("Downloads", substring = false, timeoutMillis = 5_000)
        robot.waitUntil(timeoutMillis = 5_000) {
            (robot.textCount("4 Downloads") == 0)
        }

        robot.runOnActivity { dispatchKey(KeyEvent.KEYCODE_BACK) }
        robot.awaitExactText("4 Downloads", timeoutMillis = 5_000)

        robot.pressDirectionCenter()
        robot.awaitExactText("Downloads", substring = false, timeoutMillis = 5_000)
    }

    @Test
    fun homeRestoresTheSelectedRowAfterBack() {
        runBlocking {
            seedEpisode("e2", "Second episode", publishedAt = 2_000)
            seedEpisode("e3", "Third episode", publishedAt = 3_000)
        }
        robot.awaitExactText("Third episode", timeoutMillis = 5_000)

        robot.pressDirectionDown()
        robot.pressDirectionCenter()
        robot.awaitExactText("Show notes", timeoutMillis = 5_000)

        robot.runOnActivity { dispatchKey(KeyEvent.KEYCODE_BACK) }
        robot.awaitExactText("Third episode", timeoutMillis = 5_000)

        robot.pressDirectionCenter()
        robot.awaitAbsentText("Podcasts", timeoutMillis = 5_000)
        robot.assertTextDisplayed("Second episode")
        robot.assertTextAbsent("Third episode")
    }

    private fun seedInProgressEpisode() {
        runBlocking {
            seedEpisode(
                id = IN_PROGRESS_ID,
                title = IN_PROGRESS_TITLE,
                positionMs = 120_000,
                lastPlayedAt = 5_000,
                publishedAt = 500,
            )
        }
    }

    @Test
    fun theEmptyStateKeepsTheHintBarAtTheBottom() {
        runBlocking { database.clearAllTables() }
        robot.awaitExactText("No podcasts yet — open More to search or add a feed URL", timeoutMillis = 5_000,)
        robot.assertTextAbsent("Press ► for New releases")

        val root = robot.rootBounds()
        val hint = robot.textBounds("More")

        assertTrue(
            "hint bottom ${hint.bottom} should sit near the root bottom ${root.bottom}",
            hint.bottom > root.bottom - 48.dp,
        )
    }

    private fun seedNewestEpisode() {
        runBlocking {
            seedEpisode(
                id = NEWEST_ID,
                title = NEWEST_TITLE,
                publishedAt = 2_000,
            )
        }
    }

    private companion object {
        const val SHOW_TITLE = "Instrumented Show"
        const val EPISODE_ID = "instrumented-episode"
        const val EPISODE_TITLE = "Instrumented episode title"
        const val IN_PROGRESS_ID = "instrumented-in-progress"
        const val IN_PROGRESS_TITLE = "Instrumented in-progress episode"
        const val NEWEST_ID = "instrumented-newest"
        const val NEWEST_TITLE = "Instrumented newest episode"
    }
}
