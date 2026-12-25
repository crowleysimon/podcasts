package com.crowleysimon.podcasts.ui.screens.addurl

import androidx.compose.ui.unit.dp
import android.content.Context
import com.crowleysimon.podcasts.testing.robots.RobotKey
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.feed.FeedDiscovery
import com.crowleysimon.podcasts.feed.FeedParser
import com.crowleysimon.podcasts.feed.ParsedPodcast
import com.crowleysimon.podcasts.network.FeedFetcher
import com.crowleysimon.podcasts.network.FetchResult
import com.crowleysimon.podcasts.ui.nav.AppController
import com.crowleysimon.podcasts.ui.nav.Navigator
import com.crowleysimon.podcasts.ui.nav.PreviewArgs
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.AddUrlScreenRobot

/**
 * AddUrlScreen had no render test. It is the only way into a podcast that is not
 * already in the directory, so the field, the status line, the Down-to-Fetch
 * handoff and the hint bar all have to actually work for a user typing a URL
 * on a TV remote.
 */
@RunWith(RobolectricTestRunner::class)
class AddUrlScreenTest {
    @get:Rule
    val robot = AddUrlScreenRobot()

    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var controller: AppController

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class OkFetcher : FeedFetcher {
        override suspend fun fetch(url: String, etag: String?, lastModified: String?): FetchResult =
            FetchResult(200, "<rss/>", null, null)
    }

    private class FixedParser : FeedParser {
        override suspend fun parse(xml: String): ParsedPodcast = ParsedPodcast(
            title = "Parsed Show",
            author = "Parsed Author",
            descriptionHtml = null,
            imageUrl = null,
            siteUrl = null,
            episodes = emptyList(),
        )
    }

    private val viewModels = mutableListOf<AddUrlViewModel>()
    private val previews = mutableListOf<PreviewArgs>()
    private val openedShows = mutableListOf<String>()
    private var closed = 0

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        controller = AppController(Navigator())
    }

    @After
    fun tearDown() {
        viewModels.forEach { it.viewModelScope.cancel() }
        drainMainLooperUntil { viewModels.all { it.viewModelScope.coroutineContext[Job]?.isCompleted == true } }
        runBlocking {
            viewModels.forEach { it.viewModelScope.coroutineContext[Job]?.join() }
        }
        database.close()
    }

    private fun showScreen() {
        val viewModel = AddUrlViewModel(FeedDiscovery(OkFetcher(), FixedParser()), podcasts)
            .also { viewModels += it }
        robot.setContent {
            AddUrlScreen(
                controller = controller,
                onPreview = { previews += it },
                onOpenShow = { openedShows += it },
                onClose = { closed++ },
                viewModel = viewModel,
            )
        }
        robot.assertTextDisplayed(str(R.string.title_add_by_url))
    }

    private fun str(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)

    private fun typeUrl(value: String) {
        robot.typeIntoTextField(value)
    }

    /** The keypad path: Down hands focus to the action row, then OK runs it. */
    private fun pressDownThenOk() {
        robot.pressDirectionDown()
        robot.pressDirectionCenter()
    }

    @Test
    fun `the header, the URL prompt and the Down hint are on screen while the field holds focus`() {
        showScreen()

        robot.assertTextDisplayed(str(R.string.title_add_by_url))
        robot.assertTextDisplayed(str(R.string.addurl_field_prefix))
        // The field owns focus, so the bar promises Down: the IME swallows OK
        // and Back only backspaces. Down lands on the single action row, which
        // names the action until there is something to open.
        robot.assertTextDisplayed("Down")
        robot.assertTextInsideTagDisplayed(str(R.string.addurl_fetch), "addurl-action")
        robot.assertTextAbsent(str(R.string.hint_close))
    }

    @Test
    fun `the hint bar pins to the bottom of the screen`() {
        showScreen()

        val gap = robot.clippedRootBounds().bottom -
            robot.clippedTagBounds("hint-bar").bottom
        assertTrue("the hint bar must pin to the root bottom (gap=$gap)", gap < 8.dp)
    }

    @Test
    fun `leaving the field hides the hint bar`() {
        showScreen()

        // Once focus leaves the IME field for the action row, OK and Back are
        // self-evident, so the hint bar hides its dock.
        robot.pressDirectionDown()
        robot.assertTagAbsent("hint-bar")
        robot.assertTextAbsent(str(R.string.hint_close))
    }

    @Test
    fun `a non-https url is rejected in the status line`() {
        showScreen()

        typeUrl("http://example.com/feed")
        pressDownThenOk()

        // Resolved from a resource now, so it is asserted through getString
        // rather than as a literal.
        robot.assertTextDisplayed(str(R.string.addurl_https_only))
        assertTrue(previews.isEmpty())
    }

    @Test
    fun `a valid feed offers a preview row and OK then opens the preview`() {
        showScreen()

        typeUrl("https://example.com/feed")
        robot.pressDirectionCenter()

        val expected = context.getString(R.string.addurl_preview, "Parsed Show")
        robot.awaitExactText(expected, timeoutMillis = 5_000)
        robot.assertTextDisplayed(expected)
        // While the field stays focused, the IME hint switches from "Fetch" to "Open".
        robot.assertTaggedTextDisplayed(str(R.string.hint_open), "hint-OK")
        robot.assertTextAbsent(str(R.string.addurl_fetch))

        robot.clickTag("hint-OK")

        assertEquals(listOf("https://example.com/feed"), previews.map { it.feedUrl })
        assertEquals(listOf("Parsed Show"), previews.map { it.title })
    }

    @Test
    fun `an already-subscribed feed offers to open the show instead`() {
        runBlocking {
            podcasts.addPodcast("Existing Show", "https://example.com/feed", null, null, null, null)
        }
        showScreen()

        typeUrl("https://example.com/feed")
        pressDownThenOk()

        robot.awaitExactText(str(R.string.addurl_already_subscribed), timeoutMillis = 5_000,)
        robot.clickText(str(R.string.addurl_already_subscribed))

        assertEquals(1, openedShows.size)
        assertTrue(previews.isEmpty())
    }
}
