package com.crowleysimon.podcasts.testing

import com.crowleysimon.podcasts.feed.FeedParser
import com.crowleysimon.podcasts.feed.PodcastFeedParser
import com.crowleysimon.podcasts.network.FeedFetcher
import com.crowleysimon.podcasts.network.FetchResult
import com.crowleysimon.podcasts.network.HttpFeedFetcher
import com.crowleysimon.podcasts.work.RefreshSummary
import com.crowleysimon.podcasts.work.Refresher
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.rules.ExternalResource

/**
 * The seam that lets a test put the *real* [HttpFeedFetcher] and the *real*
 * [PodcastFeedParser] behind the Hilt graph, with a [MockWebServer] as the only
 * fake.
 *
 * `TestBindingsModule` resolves the fetcher and the parser on every call rather
 * than once at injection time, which is what lets a test install the real
 * pipeline from `@Before`, after the Compose rule has already launched
 * `MainActivity`. Uninstalled — the default for every other test — both fall
 * back to the cheap stub, so nothing else in the suite is affected.
 *
 * This is the podcasts counterpart of rss's `TestFeedNetwork`. Without it the
 * whole "fetch a feed document and act on it" journey is only ever exercised
 * against fakes, so nothing proves a real RSS document's episodes reach Room
 * with their titles, guids and audio URLs intact.
 */
object TestPodcastNetwork {
    @Volatile
    private var fetcher: FeedFetcher? = null

    @Volatile
    private var parser: FeedParser? = null

    @Volatile
    private var refresher: Refresher? = null

    /** The installed fetcher's answer, or null when nothing is installed. */
    suspend fun fetch(url: String, etag: String?, lastModified: String?): FetchResult? =
        fetcher?.fetch(url, etag, lastModified)

    suspend fun parse(xml: String) = parser?.parse(xml)

    suspend fun refreshAll(): RefreshSummary? = refresher?.refreshAll()

    suspend fun refreshFeed(podcastId: String): RefreshSummary? = refresher?.refreshFeed(podcastId)

    internal fun install(
        fetcher: FeedFetcher = HttpFeedFetcher(OkHttpClient()),
        parser: FeedParser = PodcastFeedParser(),
        refresher: Refresher? = null,
    ) {
        this.fetcher = fetcher
        this.parser = parser
        this.refresher = refresher
    }

    /** Puts the production [RefreshRunner] on the graph, built by the caller from real collaborators. */
    internal fun installRefresher(refresher: Refresher) {
        this.refresher = refresher
    }

    internal fun uninstall() {
        fetcher = null
        parser = null
        refresher = null
    }
}

/**
 * Owns a [MockWebServer] for one test and wires the real fetcher and parser into
 * the Hilt graph for its duration. Teardown runs even when the test body throws,
 * so a red test cannot leak a MockWebServer-backed graph into the next class.
 */
class MockPodcastNetworkRule : ExternalResource() {
    private lateinit var server: MockWebServer

    override fun before() {
        server = MockWebServer().apply { start() }
        TestPodcastNetwork.install()
    }

    override fun after() {
        TestPodcastNetwork.uninstall()
        if (::server.isInitialized) server.shutdown()
    }

    fun useRealRefresher(refresher: Refresher) = TestPodcastNetwork.installRefresher(refresher)

    /**
     * Replaces the HTTP boundary with a test-owned fetcher (the parser stays
     * real), for tests whose URL must be https — MockWebServer here is
     * cleartext, and AddUrl only accepts https feeds.
     */
    fun useFetcher(fetcher: FeedFetcher) =
        TestPodcastNetwork.install(fetcher = fetcher, parser = PodcastFeedParser())

    fun url(path: String = "/feed.xml"): String = server.url(path).toString()

    fun enqueueNotModified() {
        enqueue(status = 304)
    }

    /** Discards every request recorded so far, so the next [takeConditionalRequest] is a new one. */
    fun drainRequests() {
        val deadline = System.currentTimeMillis() + REQUEST_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            server.takeRequest(1, TimeUnit.SECONDS) ?: return
        }
    }

    /**
     * The `If-None-Match` header of the next request that carried one, or null. Proves the
     * ETag a previous response carried was stored and replayed, rather than the assertion
     * inferring it from the 304 alone.
     */
    fun takeConditionalRequest(): String? {
        val deadline = System.currentTimeMillis() + REQUEST_TIMEOUT_MS
        while (System.currentTimeMillis() < deadline) {
            val request = server.takeRequest(1, TimeUnit.SECONDS) ?: return null
            request.getHeader("If-None-Match")?.let { return it }
        }
        return null
    }

    fun enqueue(status: Int, body: String? = null, etag: String? = null) {
        server.enqueue(
            MockResponse()
                .setResponseCode(status)
                .apply { if (etag != null) addHeader("ETag", etag) }
                .apply { if (body != null) setBody(body) },
        )
    }

    /** A complete RSS 2.0 podcast document the real parser accepts. */
    fun enqueueFeed(
        title: String,
        author: String? = null,
        items: List<FeedItem>,
        etag: String? = null,
    ) {
        val itemXml = items.joinToString("\n") { item ->
            """
            <item>
              <title>${item.title}</title>
              <guid isPermaLink="false">${item.guid}</guid>
              <link>${item.link}</link>
              <pubDate>${item.pubDate}</pubDate>
              <enclosure url="${item.audioUrl}" type="audio/mpeg" length="${item.audioLength}"/>
              <description><![CDATA[${item.body}]]></description>
            </item>
            """.trimIndent()
        }
        enqueue(
            status = 200,
            body = """
                <?xml version="1.0"?>
                <rss version="2.0" xmlns:itunes="http://www.itunes.com/dtds/podcast-1.0.dtd">
                  <channel>
                    <title>$title</title>
                    <link>https://served.example</link>
                    <description>A served show</description>
                    ${author?.let { "<itunes:author>$it</itunes:author>" } ?: ""}
                    $itemXml
                  </channel>
                </rss>
            """.trimIndent(),
            etag = etag,
        )
    }

    data class FeedItem(
        val title: String,
        val guid: String,
        val link: String,
        val audioUrl: String,
        val pubDate: String,
        val body: String = "Served episode body",
        val audioLength: Long = 1_024L,
    )

    private companion object {
        const val REQUEST_TIMEOUT_MS = 2_000L
    }
}
