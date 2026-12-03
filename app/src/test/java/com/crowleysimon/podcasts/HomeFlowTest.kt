package com.crowleysimon.podcasts

import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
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

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class HomeFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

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
        composeRule.onNodeWithText("Podcasts").assertIsDisplayed()
        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.waitUntilDoesNotExist(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.onNodeWithText(EPISODE_TITLE).assertIsDisplayed()
        composeRule.onNodeWithText(SHOW_TITLE, substring = true).assertIsDisplayed()
    }

    @Test
    fun poundOpensTheEmptyPlayerWhenNothingIsPlaying() {
        composeRule.onNodeWithText("Podcasts").assertIsDisplayed()
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_POUND) }

        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Nothing is playing").assertIsDisplayed()

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_POUND) }
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Podcasts").assertIsDisplayed()
    }

    @Test
    fun moreOpensSearch() {
        composeRule.onNodeWithText("Podcasts").assertIsDisplayed()
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }

        composeRule.waitUntilDoesNotExist(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("9 Search").performClick()

        composeRule.waitUntilExactlyOneExists(
            hasText("Search: ", substring = true),
            timeoutMillis = 5_000,
        )
        composeRule.onNodeWithText("Search: ", substring = true).assertIsDisplayed()
    }

    @Test
    fun starOpensMore() {
        composeRule.onNodeWithText("Podcasts").assertIsDisplayed()
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }

        composeRule.waitUntilDoesNotExist(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("More").assertIsDisplayed()
    }

    @Test
    fun rightSwitchesToNewReleases() {
        seedInProgressEpisode()
        composeRule.waitUntilExactlyOneExists(hasText(IN_PROGRESS_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText(EPISODE_TITLE).assertDoesNotExist()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }

        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText("New releases").assertIsSelected()
    }

    @Test
    fun leftReturnsToInProgress() {
        seedInProgressEpisode()
        composeRule.waitUntilExactlyOneExists(hasText(IN_PROGRESS_TITLE), timeoutMillis = 5_000)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }

        composeRule.waitUntilDoesNotExist(hasText(EPISODE_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText(IN_PROGRESS_TITLE).assertIsDisplayed()
        composeRule.onNodeWithText("In progress").assertIsSelected()
    }

    @Test
    fun tappingATabSwitchesLists() {
        seedInProgressEpisode()
        composeRule.waitUntilExactlyOneExists(hasText(IN_PROGRESS_TITLE), timeoutMillis = 5_000)

        composeRule.onNodeWithText("New releases").performClick()

        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText("New releases").assertIsSelected()
    }

    @Test
    fun emptyInProgressTabShowsItsMessage() {
        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }

        composeRule.waitUntilExactlyOneExists(
            hasText("Nothing in progress — episodes you start show up here"),
            timeoutMillis = 5_000,
        )
        composeRule.onNodeWithText("Press ► for New releases").assertIsDisplayed()
    }

    @Test
    fun emptyListsHideThePrimaryHintAndRestoreItWithRows() {
        runBlocking { database.clearAllTables() }
        composeRule.waitUntilExactlyOneExists(
            hasText("No podcasts yet — open More to search or add a feed URL"),
            timeoutMillis = 5_000,
        )
        // Fresh install: there is nothing to open, so OK must not promise an action.
        composeRule.onNodeWithTag("hint-OK").assertDoesNotExist()
        composeRule.onNodeWithText("Open").assertDoesNotExist()
        composeRule.onNodeWithText("Player").assertIsDisplayed()
        composeRule.onNodeWithText("More").assertIsDisplayed()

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
        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)
        // A row exists again, so OK Open is a real action.
        composeRule.onNodeWithTag("hint-OK").assertExists()
        composeRule.onNodeWithText("Open").assertIsDisplayed()
        composeRule.onNodeWithText("More").assertIsDisplayed()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        composeRule.waitUntilExactlyOneExists(
            hasText("Nothing in progress — episodes you start show up here"),
            timeoutMillis = 5_000,
        )
        // The empty tab offers the tab switch that actually works, not a dead OK.
        composeRule.onNodeWithTag("hint-OK").assertDoesNotExist()
        composeRule.onNodeWithTag("hint-►").assertExists()
        composeRule.onNodeWithText("Open").assertDoesNotExist()
        composeRule.onNodeWithText("More").assertIsDisplayed()

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithTag("hint-OK").assertExists()

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }
        composeRule.waitUntilExactlyOneExists(hasText("2 Queue"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("2 Queue").performClick()
        composeRule.waitUntilExactlyOneExists(
            hasText("Queue is empty — use Add to queue on an episode"),
            timeoutMillis = 5_000,
        )
        composeRule.waitForIdle()
        // An empty queue has nothing to choose.
        composeRule.onNodeWithTag("hint-OK").assertDoesNotExist()
        composeRule.onNodeWithText("Choose").assertDoesNotExist()
        composeRule.onNodeWithText("Player").assertIsDisplayed()
        composeRule.onNodeWithText("More").assertIsDisplayed()

        runBlocking { queue.enqueue(EPISODE_ID) }
        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithTag("hint-OK").assertExists()
        composeRule.onNodeWithText("Choose").assertIsDisplayed()
        composeRule.onNodeWithText("Player").assertIsDisplayed()
        composeRule.onNodeWithText("More").assertIsDisplayed()
    }

    @Test
    fun oneRowTabsDoNotShowTheHint() {
        seedInProgressEpisode()
        composeRule.waitUntilExactlyOneExists(hasText(IN_PROGRESS_TITLE), timeoutMillis = 5_000)
        composeRule.onNodeWithText("In progress").assertIsSelected()

        composeRule.onNodeWithText("Press ► for New releases").assertDoesNotExist()
    }

    @Test
    fun defaultTabIsNewReleasesWhenNothingIsInProgress() {
        composeRule.waitUntilExactlyOneExists(hasText(EPISODE_TITLE), timeoutMillis = 5_000)

        composeRule.onNodeWithText("New releases").assertIsSelected()
        composeRule.onNodeWithText("In progress").assertIsNotSelected()
    }

    @Test
    fun theRefreshBannerRetriesFromTheList() {
        runBlocking {
            val podcast = database.podcastDao().activePodcasts().first()
            database.podcastDao().upsertPodcast(podcast.copy(lastResult = "error"))
        }
        composeRule.waitUntilExactlyOneExists(
            hasText("Some shows failed to refresh — OK to retry"),
            timeoutMillis = 5_000,
        )
        val before = (refresher as FakeRefresher).calls

        composeRule.onNodeWithTag("home-list").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onNodeWithText("Some shows failed to refresh — OK to retry").assertIsFocused()
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            (refresher as FakeRefresher).calls > before
        }
    }

    @Test
    fun downWrapsFromTheLastRowToTheFirst() {
        seedNewestEpisode()
        composeRule.waitUntilExactlyOneExists(hasText(NEWEST_TITLE), timeoutMillis = 5_000)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.waitUntilDoesNotExist(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.onNodeWithText(NEWEST_TITLE).assertIsDisplayed()
    }

    @Test
    fun upWrapsFromTheFirstRowToTheLast() {
        seedNewestEpisode()
        composeRule.waitUntilExactlyOneExists(hasText(NEWEST_TITLE), timeoutMillis = 5_000)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }

        composeRule.waitUntilDoesNotExist(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.onNodeWithText(EPISODE_TITLE).assertIsDisplayed()
    }

    @Test
    fun moreRestoresTheShortcutRowAfterBack() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }
        composeRule.waitUntilExactlyOneExists(hasText("4 Downloads"), timeoutMillis = 5_000)

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_4) }
        composeRule.waitUntilExactlyOneExists(hasText("Downloads", substring = false), timeoutMillis = 5_000)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodes(hasText("4 Downloads")).fetchSemanticsNodes().isEmpty()
        }

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_BACK) }
        composeRule.waitUntilExactlyOneExists(hasText("4 Downloads"), timeoutMillis = 5_000)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntilExactlyOneExists(hasText("Downloads", substring = false), timeoutMillis = 5_000)
    }

    @Test
    fun homeRestoresTheSelectedRowAfterBack() {
        runBlocking {
            seedEpisode("e2", "Second episode", publishedAt = 2_000)
            seedEpisode("e3", "Third episode", publishedAt = 3_000)
        }
        composeRule.waitUntilExactlyOneExists(hasText("Third episode"), timeoutMillis = 5_000)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntilExactlyOneExists(hasText("Show notes"), timeoutMillis = 5_000)

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_BACK) }
        composeRule.waitUntilExactlyOneExists(hasText("Third episode"), timeoutMillis = 5_000)

        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntilDoesNotExist(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Second episode").assertIsDisplayed()
        composeRule.onNodeWithText("Third episode").assertDoesNotExist()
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
        composeRule.waitUntilExactlyOneExists(
            hasText("No podcasts yet — open More to search or add a feed URL"),
            timeoutMillis = 5_000,
        )
        composeRule.onNodeWithText("Press ► for New releases").assertDoesNotExist()

        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        val hint = composeRule.onNodeWithText("More").getUnclippedBoundsInRoot()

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
