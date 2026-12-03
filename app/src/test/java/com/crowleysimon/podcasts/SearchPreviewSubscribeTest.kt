package com.crowleysimon.podcasts

import android.content.Intent
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class SearchPreviewSubscribeTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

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

        composeRule.onNodeWithText("1 Subscribe").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            // Room read of the subscribed show; the Subscribe click does not pump.
            composeRule.waitForIdle()
            runBlocking { podcasts.getPodcastByUrl("https://found.example/feed") } != null
        }
        composeRule.waitUntilDoesNotExist(hasText("1 Subscribe"), timeoutMillis = 5_000)
        composeRule.waitUntilExactlyOneExists(hasText("Found Show"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Filter: All").assertIsDisplayed()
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
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("hint-bar").assertDoesNotExist()

        // A number key sent while Preview is top reaches the focused row:
        // 2 opens the website and starts ACTION_VIEW for the feed URL.
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_2) }
        composeRule.waitForIdle()
        val website = composeRule.activity.nextStartedIntent()
        assertEquals("the 2 shortcut must open the website", Intent.ACTION_VIEW, website?.action)
        assertEquals("https://found.example/feed", website?.data?.toString())

        // Down moves the highlight; the row selection is the observable the
        // DpadList/FocusableRow pair exists for.
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_DPAD_DOWN) }
        composeRule.waitForIdle()
        assertRowSelected("3 Share feed URL")

        // OK confirms the highlighted row through the key.
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_DPAD_CENTER) }
        composeRule.waitForIdle()
        val chooser = composeRule.activity.nextStartedIntent()
        assertEquals("OK must run the highlighted row", Intent.ACTION_CHOOSER, chooser?.action)
        @Suppress("DEPRECATION")
        val send = chooser?.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
        assertEquals("the highlighted row is Share, not the first row", Intent.ACTION_SEND, send?.action)
        assertEquals("https://found.example/feed", send?.getStringExtra(Intent.EXTRA_TEXT))

        // Back closes the preview and returns to the search results.
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_BACK) }
        composeRule.waitUntilExactlyOneExists(hasText("Found Show"), timeoutMillis = 5_000)
    }

    private fun openPreview() {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }
        composeRule.waitUntilExactlyOneExists(hasText("9 Search"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("9 Search").performClick()
        composeRule.waitUntilExactlyOneExists(hasSetTextAction(), timeoutMillis = 5_000)
        composeRule.onNode(hasSetTextAction()).performTextInput("found")
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_DPAD_CENTER) }
        composeRule.waitUntilExactlyOneExists(hasText("Found Show"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Found Show").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("1 Subscribe"), timeoutMillis = 5_000)
    }

    /**
     * Asserts *which* row is highlighted, through the `Selected` semantics
     * `FocusableRow` publishes for `index == selectedIndex && hasFocus`. Rows are
     * not themselves focusable — the DpadList box is — so this is the only
     * observable that says where the focus highlight is.
     */
    private fun assertRowSelected(text: String) {
        composeRule.onNode(
            isSelected() and hasAnyDescendant(hasText(text, substring = true)),
            useUnmergedTree = true,
        ).assertIsSelected()
    }
}
