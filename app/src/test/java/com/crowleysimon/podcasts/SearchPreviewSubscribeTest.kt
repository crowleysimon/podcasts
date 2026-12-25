package com.crowleysimon.podcasts

import android.content.Intent
import android.view.KeyEvent
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.network.PodcastSearchClient
import com.crowleysimon.podcasts.network.PodcastSearchResult
import com.crowleysimon.podcasts.testing.FakePodcastSearchClient
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.grantNotificationPermission
import com.crowleysimon.podcasts.testing.nextStartedIntent
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.crowleysimon.podcasts.testing.robots.SearchPreviewSubscribeRobot

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class SearchPreviewSubscribeTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val robot = SearchPreviewSubscribeRobot()

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var searchClient: PodcastSearchClient

    @Before
    fun setUp() {
        hiltRule.inject()
        grantNotificationPermission()
        runBlocking { database.clearAllTables() }
        (searchClient as FakePodcastSearchClient).results = listOf(
            PodcastSearchResult(
                collectionId = 1,
                title = "Found Show",
                author = "Found Author",
                feedUrl = "https://found.example/feed",
                artworkUrl = null,
                trackCount = 7,
                genre = "Tech",
                country = "USA",
            ),
        )
    }

    @Test
    fun searchPreviewSubscribeOpensTheShow() {
        openPreview()

        robot.clickText("1 Subscribe")
        robot.waitUntil(timeoutMillis = 5_000) {
            // Room read of the subscribed show; the Subscribe click does not pump.
            robot.waitForIdle()
            runBlocking { podcasts.getPodcastByUrl("https://found.example/feed") } != null
        }
        robot.awaitAbsentText("1 Subscribe", timeoutMillis = 5_000)
        robot.awaitExactText("Found Show", timeoutMillis = 5_000)
        robot.assertTextDisplayed("Filter: All")
        assertNotNull(runBlocking { podcasts.getPodcastByUrl("https://found.example/feed") })
    }

    /**
     * Preview's own keypad path, through the real activity: the list takes
     * focus on entry, a number shortcut runs its row's action, Down moves the
     * highlight, OK confirms the highlighted row, and Back closes the preview.
     * The hint bar stays hidden because every control on Preview is self-evident.
     */
    @Test
    fun numberKeysAndOkDriveThePreviewScreen() {
        openPreview()
        robot.waitForIdle()
        robot.assertTagAbsent("hint-bar")

        // A number key sent while Preview is top reaches the focused row:
        // 2 opens the website and starts ACTION_VIEW for the feed URL.
        robot.runOnActivity { dispatchKey(KeyEvent.KEYCODE_2) }
        robot.waitForIdle()
        val website = robot.nextStartedIntent()
        assertEquals("the 2 shortcut must open the website", Intent.ACTION_VIEW, website?.action)
        assertEquals("https://found.example/feed", website?.data?.toString())

        // Down moves the highlight; the row selection is the observable the
        // DpadList/FocusableRow pair exists for.
        robot.runOnActivity { dispatchKey(KeyEvent.KEYCODE_DPAD_DOWN) }
        robot.waitForIdle()
        assertRowSelected("3 Share feed URL")

        // OK confirms the highlighted row through the key.
        robot.dispatchKey(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.waitForIdle()
        val chooser = robot.nextStartedIntent()
        assertEquals("OK must run the highlighted row", Intent.ACTION_CHOOSER, chooser?.action)
        @Suppress("DEPRECATION")
        val send = chooser?.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertEquals("the highlighted row is Share, not the first row", Intent.ACTION_SEND, send?.action)
        assertEquals("https://found.example/feed", send?.getStringExtra(Intent.EXTRA_TEXT))

        // Back closes the preview and returns to the search results.
        robot.runOnActivity { dispatchKey(KeyEvent.KEYCODE_BACK) }
        robot.awaitExactText("Found Show", timeoutMillis = 5_000)
    }

    private fun openPreview() {
        robot.dispatchKey(KeyEvent.KEYCODE_STAR)
        robot.awaitExactText("9 Search", timeoutMillis = 5_000)
        robot.clickText("9 Search")
        robot.awaitExactTextInput(timeoutMillis = 5_000)
        robot.typeIntoTextField("found")
        robot.dispatchKey(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.awaitExactText("Found Show", timeoutMillis = 5_000)
        robot.clickText("Found Show")
        robot.awaitExactText("1 Subscribe", timeoutMillis = 5_000)
    }

    /**
     * Asserts *which* row is highlighted, through the `Selected` semantics
     * `FocusableRow` publishes for `index == selectedIndex && hasFocus`. Rows are
     * not themselves focusable — the DpadList box is — so this is the only
     * observable that says where the focus highlight is.
     */
    private fun assertRowSelected(text: String) {
        robot.assertSelectedRow(text, substring = true)
    }
}
