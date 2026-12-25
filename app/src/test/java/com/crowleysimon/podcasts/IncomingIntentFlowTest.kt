package com.crowleysimon.podcasts

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.SpannableString
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.feed.PodcastFeedParser
import com.crowleysimon.podcasts.network.FeedFetcher
import com.crowleysimon.podcasts.network.FetchResult
import com.crowleysimon.podcasts.testing.TestPodcastNetwork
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
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.crowleysimon.podcasts.testing.robots.IncomingIntentFlowRobot

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class IncomingIntentFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val fakeNetworkRule = object : ExternalResource() {
        override fun before() {
            TestPodcastNetwork.install(
                fetcher = object : FeedFetcher {
                    override suspend fun fetch(url: String, etag: String?, lastModified: String?): FetchResult {
                        val title = when (url) {
                            INITIAL_SHARED_URL -> "Shared Show"
                            ITPC_NORMALIZED_URL -> "Itpc Show"
                            PCAST_NORMALIZED_URL -> "Pcast Show"
                            PROSE_SHARED_URL -> "Prose Show"
                            else -> return FetchResult(404, null, null, null)
                        }
                        return FetchResult(200, rssFor(title), null, null)
                    }
                },
                parser = PodcastFeedParser(),
            )
        }

        override fun after() {
            TestPodcastNetwork.uninstall()
        }
    }

    @get:Rule(order = 2)
    @Suppress("DEPRECATION")
    val robot = IncomingIntentFlowRobot(INITIAL_SHARED_URL)

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var podcasts: PodcastRepository

    private lateinit var context: Context

    @Before
    fun setUp() {
        hiltRule.inject()
        context = ApplicationProvider.getApplicationContext()
        runBlocking { database.clearAllTables() }
    }

    @Test
    fun coldLaunchActionSendOpensAddUrlAndFetchesPreviewWithoutSubscribing() {
        val expectedPreview = context.getString(R.string.addurl_preview, "Shared Show")
        robot.awaitExactText(context.getString(R.string.title_add_by_url), timeoutMillis = 5_000)
        robot.awaitExactText(INITIAL_SHARED_URL, timeoutMillis = 5_000)
        robot.awaitExactText(expectedPreview, timeoutMillis = 5_000)
        robot.assertTextDisplayed(expectedPreview)
        assertNull(runBlocking { podcasts.getPodcastByUrl(INITIAL_SHARED_URL) })
    }

    @Test
    fun newIntentActionViewPodcastSchemesNormalizeAndFetchPreview() {
        deliverIntent(Intent(Intent.ACTION_VIEW, "itpc://shows.example/itpc.xml".toUri()))

        val itpcPreview = context.getString(R.string.addurl_preview, "Itpc Show")
        robot.awaitExactText(ITPC_NORMALIZED_URL, timeoutMillis = 5_000)
        robot.awaitExactText(itpcPreview, timeoutMillis = 5_000)

        deliverIntent(Intent(Intent.ACTION_VIEW, "pcast:https://shows.example/pcast.xml".toUri()))

        val pcastPreview = context.getString(R.string.addurl_preview, "Pcast Show")
        robot.awaitExactText(PCAST_NORMALIZED_URL, timeoutMillis = 5_000)
        robot.awaitExactText(pcastPreview, timeoutMillis = 5_000)
    }

    @Test
    fun newIntentActionSendWithParameterizedMimeAndSpannableExtractsUrl() {
        val intent = Intent(Intent.ACTION_SEND)
            .setType("text/plain; charset=utf-8")
            .putExtra(Intent.EXTRA_TEXT, SpannableString("Listen here: $PROSE_SHARED_URL!"))
        deliverIntent(intent)

        val expectedPreview = context.getString(R.string.addurl_preview, "Prose Show")
        robot.awaitExactText(PROSE_SHARED_URL, timeoutMillis = 5_000)
        robot.awaitExactText(expectedPreview, timeoutMillis = 5_000)
    }

    @Test
    fun newIntentActionViewHttpFeedShowsHttpsOnlyError() {
        deliverIntent(Intent(Intent.ACTION_VIEW, "feed:http://insecure.example/feed.xml".toUri()))

        robot.awaitExactText(context.getString(R.string.addurl_https_only), timeoutMillis = 5_000,)
    }

    @Test
    fun newIntentActionViewOpmlFileRoutesToMoreAndImportsSubscriptions() {
        val opmlFile = File(context.cacheDir, "subscriptions.opml").apply {
            writeText(
                """
                <?xml version="1.0"?>
                <opml version="2.0">
                  <body>
                    <outline type="rss" text="Imported Show" xmlUrl="https://imported.example/feed.xml"/>
                  </body>
                </opml>
                """.trimIndent(),
            )
        }
        deliverIntent(Intent(Intent.ACTION_VIEW, Uri.fromFile(opmlFile)))

        robot.awaitExactText(context.getString(R.string.title_more), timeoutMillis = 5_000)
        robot.awaitExactText("1 added, 0 already subscribed, 0 failed", timeoutMillis = 5_000,)
        assertNotNull(runBlocking { podcasts.getPodcastByUrl("https://imported.example/feed.xml") })
    }

    @Test
    fun newIntentActionViewOpmlMimeTypeImportsWithoutOpmlExtension() {
        val opmlFile = File(context.cacheDir, "document-42").apply {
            writeText(
                """
                <?xml version="1.0"?>
                <opml version="2.0">
                  <body>
                    <outline type="rss" text="Mime Show" xmlUrl="https://mime.example/feed.xml"/>
                  </body>
                </opml>
                """.trimIndent(),
            )
        }
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(opmlFile), "text/x-opml")
        deliverIntent(intent)

        robot.awaitExactText(context.getString(R.string.title_more), timeoutMillis = 5_000)
        robot.awaitExactText("1 added, 0 already subscribed, 0 failed", timeoutMillis = 5_000,)
        assertNotNull(runBlocking { podcasts.getPodcastByUrl("https://mime.example/feed.xml") })
    }

    @Test
    fun genericXmlViewIntentIsIgnored() {
        val xmlFile = File(context.cacheDir, "not-opml.xml").apply {
            writeText(
                """
                <?xml version="1.0"?>
                <opml version="2.0">
                  <body>
                    <outline type="rss" text="Ignored Show" xmlUrl="https://ignored.example/feed.xml"/>
                  </body>
                </opml>
                """.trimIndent(),
            )
        }
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(xmlFile), "text/xml")
        deliverIntent(intent)
        robot.waitForIdle()

        robot.assertTextDisplayed(context.getString(R.string.title_add_by_url))
        assertNull(runBlocking { podcasts.getPodcastByUrl("https://ignored.example/feed.xml") })
    }

    private fun deliverIntent(intent: Intent) {
        robot.deliverIntent(intent)
    }

    private companion object {
        const val INITIAL_SHARED_URL = "https://shows.example/shared.xml"
        const val ITPC_NORMALIZED_URL = "https://shows.example/itpc.xml"
        const val PCAST_NORMALIZED_URL = "https://shows.example/pcast.xml"
        const val PROSE_SHARED_URL = "https://shows.example/prose.xml"

        fun sendIntent(text: String): Intent = Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, text)

        fun rssFor(title: String): String = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0">
              <channel>
                <title>$title</title>
                <link>https://shows.example</link>
                <description>Test feed</description>
              </channel>
            </rss>
        """.trimIndent()
    }
}
