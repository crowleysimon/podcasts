package com.crowleysimon.podcasts

import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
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
import org.robolectric.annotation.GraphicsMode

/**
 * The two Home tabs are separate lists that can contain the same episode. Switching
 * between them must swap the content, not animate rows that appear in both tabs from
 * their old position to their new one (which reads as the list being re-ordered).
 *
 * Motion must be enabled for this to be observable: the default test clock collapses
 * animations to a single frame, so the rule forces `MotionDurationScale` to 1. Pixel
 * capture needs native graphics.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeTabSwitchAnimationTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>(
        effectContext = object : MotionDurationScale {
            override val scaleFactor: Float = 1f
        },
    )

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            database.clearAllTables()
            podcasts.addPodcast(
                title = "Instrumented Show",
                feedUrl = "https://example.com/feed.xml",
                siteUrl = null,
                descriptionHtml = null,
                author = null,
                imageUrl = null,
            )
            seedEpisode(
                id = SHARED_ID,
                title = SHARED_TITLE,
                positionMs = 120_000,
                lastPlayedAt = 5_000,
                publishedAt = 2_000,
            )
            seedEpisode(id = NEWER_ID, title = NEWER_TITLE, publishedAt = 3_000)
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
                    descriptionHtml = null,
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
    fun switchingTabsSwapsTheListsInsteadOfAnimatingSharedRows() {
        composeRule.waitUntilExactlyOneExists(hasText(SHARED_TITLE), timeoutMillis = 5_000)
        composeRule.waitForIdle()

        // Freeze the clock so the switch can be observed frame by frame.
        composeRule.mainClock.autoAdvance = false
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        val positions = (1..24).map {
            composeRule.mainClock.advanceTimeByFrame()
            composeRule.onNodeWithText(SHARED_TITLE).getUnclippedBoundsInRoot().top
        }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        // Only the pre-switch and settled positions are allowed: any more distinct
        // values mean the row tweened between the two lists.
        assertTrue(
            "the shared row should jump to its new list position, not tween: $positions",
            positions.distinct().size <= 2,
        )
    }

    @Test
    fun switchingTabsDoesNotFadeTheFocusRingOffASharedRow() {
        composeRule.waitUntilExactlyOneExists(hasText(SHARED_TITLE), timeoutMillis = 5_000)
        composeRule.waitForIdle()

        // Freeze the clock so the switch can be observed frame by frame.
        composeRule.mainClock.autoAdvance = false
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        val borders = (1..10).map {
            composeRule.mainClock.advanceTimeByFrame()
            focusBorderPixel(SHARED_TITLE)
        }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        // Only the focused and unfocused colours are allowed: any more distinct values
        // mean the outgoing row's ring faded out instead of switching off.
        assertTrue(
            "the outgoing row's focus ring should switch off, not fade: $borders",
            borders.distinct().size <= 2,
        )
    }

    /** The border pixel of the row containing [title] (2dp inside the 6dp list padding). */
    private fun focusBorderPixel(title: String): Triple<Int, Int, Int> {
        val bounds = composeRule.onNodeWithText(title).getUnclippedBoundsInRoot()
        val density = composeRule.density
        val listLeft = composeRule.onNodeWithTag("home-list").getUnclippedBoundsInRoot().left
        val x = with(density) { (listLeft + 7.dp).toPx() }.toInt()
        val centerY = (bounds.top + bounds.bottom) / 2
        val y = with(density) { centerY.toPx() }.toInt()
        val pixels = composeRule.onRoot().captureToImage().toPixelMap()
        val color = pixels[x.coerceIn(0, pixels.width - 1), y.coerceIn(0, pixels.height - 1)]
        return Triple((color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt())
    }

    private companion object {
        const val SHARED_ID = "instrumented-shared"
        const val SHARED_TITLE = "Instrumented shared episode"
        const val NEWER_ID = "instrumented-newer"
        const val NEWER_TITLE = "Instrumented newer episode"
    }
}
