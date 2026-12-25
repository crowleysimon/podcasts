package com.crowleysimon.podcasts

import android.view.KeyEvent
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.testing.dispatchKey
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
import com.crowleysimon.podcasts.testing.robots.SubscriptionsScreenFlowRobot

/**
 * The Subscriptions screen's own keypad path, through the real activity and
 * real key events: `*` opens More, `3` opens Subscriptions, the list owns
 * focus on entry, Down moves the highlight, and `*` opens Show options for the
 * highlighted show (the screen's key override). Unsubscribing the highlighted
 * show shrinks the list, so the highlight must land on a remaining row and the
 * keys must keep working -- the selected-index clamp every other dynamic list
 * carries has to run here too, or the screen has no cursor and `*`/OK fall on
 * no show until the user happens to press a direction.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class SubscriptionsScreenFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val robot = SubscriptionsScreenFlowRobot()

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
                title = FIRST_SHOW,
                feedUrl = "https://example.com/first.xml",
                siteUrl = null,
                descriptionHtml = null,
                author = null,
                imageUrl = null,
            )
            podcasts.addPodcast(
                title = SECOND_SHOW,
                feedUrl = "https://example.com/second.xml",
                siteUrl = null,
                descriptionHtml = null,
                author = null,
                imageUrl = null,
            )
        }
    }

    private fun press(keyCode: Int) {
        robot.runOnActivity { dispatchKey(keyCode) }
        robot.waitForIdle()
    }

    private fun openSubscriptions() {
        robot.awaitExactText("Podcasts", timeoutMillis = 10_000)
        press(KeyEvent.KEYCODE_STAR)
        robot.awaitExactText("3 Subscriptions", timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_3)
        robot.awaitExactText(FIRST_SHOW, timeoutMillis = 5_000)
        robot.awaitExactText(SECOND_SHOW, timeoutMillis = 5_000)
    }

    /**
     * Asserts *which* row is highlighted, through the `Selected` semantics
     * `FocusableRow` publishes for `index == selectedIndex && hasFocus`. Rows
     * are not themselves focusable -- the DpadList box is -- so this is the
     * only observable that says where the cursor is.
     */
    private fun assertRowSelected(text: String) {
        robot.waitUntil(timeoutMillis = 5_000) {
            (robot.selectedRowCount(text) > 0)
        }
        robot.assertSelectedRow(text)
    }

    @Test
    fun subscriptionKeysKeepARealRowHighlightedWhenAnUnsubscribeShrinksTheList() {
        openSubscriptions()

        assertRowSelected(FIRST_SHOW)
        press(KeyEvent.KEYCODE_DPAD_DOWN)
        robot.waitForIdle()
        assertRowSelected(SECOND_SHOW)

        // `*` is the screen's own key override: Show options opens for the
        // highlighted show, not for the first one.
        press(KeyEvent.KEYCODE_STAR)
        robot.awaitExactText("Show options", timeoutMillis = 5_000)
        robot.assertTextDisplayed(SECOND_SHOW, substring = true)
        press(KeyEvent.KEYCODE_BACK)
        robot.awaitExactText(SECOND_SHOW, timeoutMillis = 5_000)

        // Unsubscribe the highlighted show via its own Show screen, which lands
        // back on Subscriptions with one row left.
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.awaitExactText("Filter: All", timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_STAR)
        robot.awaitExactText("Show options", timeoutMillis = 5_000)
        robot.assertTextDisplayed(SECOND_SHOW, substring = true)
        robot.clickText("7 Unsubscribe", substring = true)
        robot.awaitExactText("Remove $SECOND_SHOW and its episodes?", timeoutMillis = 5_000,)
        robot.clickActionableDialogText("Unsubscribe")
        robot.awaitAbsentText(SECOND_SHOW, timeoutMillis = 5_000)
        robot.awaitExactText(FIRST_SHOW, timeoutMillis = 5_000)

        // The list shrank under the cursor: a real row must hold the highlight
        // and the keys must keep working on it.
        assertRowSelected(FIRST_SHOW)
        press(KeyEvent.KEYCODE_STAR)
        robot.awaitExactText("Show options", timeoutMillis = 5_000)
        robot.assertTextDisplayed(FIRST_SHOW, substring = true)
        press(KeyEvent.KEYCODE_BACK)
        robot.awaitExactText(FIRST_SHOW, timeoutMillis = 5_000)

        press(KeyEvent.KEYCODE_DPAD_CENTER)
        robot.awaitExactText("Filter: All", timeoutMillis = 5_000)
        robot.assertTextDisplayed(FIRST_SHOW, substring = true)
    }

    private companion object {
        const val FIRST_SHOW = "AAA First Show"
        const val SECOND_SHOW = "ZZZ Second Show"
    }
}
