package com.crowleysimon.podcasts

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.pressDownUntilRowDisplayed
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * End-to-end OPML import with mixed outcomes (new HTTPS feed, duplicate feed,
 * and failed HTTP feed) followed by keypad-driven retry on `MoreScreen`:
 * - Importing an OPML file via `ACTION_VIEW` routes to `MoreScreen`, inserts
 *   the new HTTPS feed, skips the duplicate, and surfaces the failed HTTP feed
 *   as an inline retry row.
 * - Navigating down to the failed-feed retry row with the D-pad and pressing OK
 *   upgrades the URL to HTTPS, inserts the podcast into Room, removes the
 *   failed row, and reports `"Added <title>"`.
 * - Navigating to Subscriptions shows all three shows, and Back unwinds
 *   cleanly through More to Home.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class OpmlImportRetryFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var podcasts: PodcastRepository

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            database.clearAllTables()
            podcasts.addPodcast(
                title = EXISTING_TITLE,
                feedUrl = EXISTING_URL,
                siteUrl = null,
                descriptionHtml = null,
                author = null,
                imageUrl = null,
            )
        }
    }

    private fun press(keyCode: Int) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode) }
        composeRule.waitForIdle()
    }

    private fun pressBack() {
        composeRule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    @Test
    fun opmlImportSurfacesFailedFeedAndKeypadRetryUpgradesAndSubscribesIt() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)

        val opmlFile = File(context.cacheDir, "mixed-import.opml").apply {
            writeText(
                """
                <?xml version="1.0" encoding="UTF-8"?>
                <opml version="2.0">
                  <body>
                    <outline type="rss" text="$NEW_TITLE" xmlUrl="$NEW_URL"/>
                    <outline type="rss" text="$EXISTING_TITLE" xmlUrl="$EXISTING_URL"/>
                    <outline type="rss" text="$HTTP_TITLE" xmlUrl="$HTTP_URL"/>
                  </body>
                </opml>
                """.trimIndent(),
            )
        }

        composeRule.runOnUiThread {
            composeRule.activity.handleIncomingIntent(Intent(Intent.ACTION_VIEW, Uri.fromFile(opmlFile)))
        }
        composeRule.waitForIdle()

        // MoreScreen opens with the mixed import summary and the failed-feed retry row.
        composeRule.waitUntilExactlyOneExists(
            hasText(context.getString(R.string.title_more)),
            timeoutMillis = 5_000,
        )
        composeRule.waitUntilExactlyOneExists(
            hasText("1 added, 1 already subscribed, 1 failed"),
            timeoutMillis = 5_000,
        )

        assertNotNull("new HTTPS feed must be added", runBlocking { podcasts.getPodcastByUrl(NEW_URL) })
        assertNull("HTTP feed must not be added before retry", runBlocking { podcasts.getPodcastByUrl(HTTP_URL) })
        assertNull("upgraded HTTPS URL must not exist before retry", runBlocking { podcasts.getPodcastByUrl(UPGRADED_URL) })

        val retryLabel = context.getString(R.string.more_failed_feed_retry, HTTP_TITLE)
        composeRule.pressDownUntilRowDisplayed(retryLabel)
        repeat(15) {
            val isFocused = composeRule.onAllNodes(
                isSelected() and hasAnyDescendant(hasText(retryLabel)),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().isNotEmpty()
            if (isFocused) return@repeat
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            composeRule.waitForIdle()
        }

        // Confirm the focused failed-feed row with OK to retry with HTTPS upgrade.
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitForIdle()

        composeRule.waitUntilExactlyOneExists(hasText("Added $HTTP_TITLE"), timeoutMillis = 5_000)
        composeRule.waitUntilDoesNotExist(hasText(retryLabel), timeoutMillis = 5_000)
        assertNotNull(
            "retrying the HTTP feed must upgrade it to HTTPS and store it in Room",
            runBlocking { podcasts.getPodcastByUrl(UPGRADED_URL) },
        )

        // Open Subscriptions via shortcut 3 and verify all three shows are present.
        press(KeyEvent.KEYCODE_3)
        composeRule.waitUntilExactlyOneExists(
            hasText(context.getString(R.string.title_subscriptions)),
            timeoutMillis = 5_000,
        )
        composeRule.waitUntilExactlyOneExists(hasText(EXISTING_TITLE), timeoutMillis = 5_000)
        composeRule.waitUntilExactlyOneExists(hasText(NEW_TITLE), timeoutMillis = 5_000)
        composeRule.waitUntilExactlyOneExists(hasText(HTTP_TITLE), timeoutMillis = 5_000)

        // Back unwinds Subscriptions -> More -> Home.
        pressBack()
        composeRule.waitUntilExactlyOneExists(
            hasText(context.getString(R.string.title_more)),
            timeoutMillis = 5_000,
        )
        pressBack()
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
    }

    private companion object {
        const val EXISTING_TITLE = "Existing Show"
        const val EXISTING_URL = "https://existing.example/feed.xml"
        const val NEW_TITLE = "Fresh Show"
        const val NEW_URL = "https://fresh.example/feed.xml"
        const val HTTP_TITLE = "Legacy Radio"
        const val HTTP_URL = "http://legacy.example/feed.xml"
        const val UPGRADED_URL = "https://legacy.example/feed.xml"
    }
}
