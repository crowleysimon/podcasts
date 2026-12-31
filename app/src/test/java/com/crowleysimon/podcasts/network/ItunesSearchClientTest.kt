package com.crowleysimon.podcasts.network

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ItunesSearchClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: ItunesSearchClient
    private lateinit var lastRequest: Request

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val httpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                lastRequest = request
                chain.proceed(
                    request.newBuilder()
                        .url(
                            request.url.newBuilder()
                                .scheme(server.url("/").scheme)
                                .host(server.hostName)
                                .port(server.port)
                                .build(),
                        )
                        .build(),
                )
            }
            .build()
        client = ItunesSearchClient(httpClient)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private val resultsJson = """
        {
          "resultCount": 3,
          "results": [
            {
              "collectionId": 1,
              "collectionName": "Show A",
              "artistName": "Author A",
              "feedUrl": "https://example.com/a.xml",
              "artworkUrl600": "https://example.com/a.jpg",
              "trackCount": 12,
              "primaryGenreName": "Technology",
              "country": "USA",
              "releaseDate": "2020-01-01T00:00:00Z"
            },
            { "collectionId": 2, "collectionName": "No feed" },
            {
              "collectionId": 3,
              "collectionName": "Show B",
              "feedUrl": "https://example.com/b.xml"
            }
          ]
        }
    """.trimIndent()

    @Test
    fun `parses results and drops entries without a feed url`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody(resultsJson))

        val results = client.search("kotlin")

        assertEquals(2, results.size)
        assertEquals("Show A", results[0].title)
        assertEquals("Author A", results[0].author)
        assertEquals("https://example.com/a.xml", results[0].feedUrl)
        assertEquals("https://example.com/a.jpg", results[0].artworkUrl)
        assertEquals(12, results[0].trackCount)
        assertEquals("Technology", results[0].genre)
        assertEquals("Show B", results[1].title)
    }

    @Test
    fun `sends the documented query parameters`() = runTest {
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"results":[]}"""))

        client.search("kotlin podcasts")

        val recorded = server.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull("the search request was never sent", recorded)
        val url = recorded!!.requestUrl
        assertNotNull(url)
        assertEquals("/search", url!!.encodedPath)
        assertEquals("itunes.apple.com", lastRequest.url.host)
        assertEquals("podcast", url.queryParameter("media"))
        assertEquals("podcast", url.queryParameter("entity"))
        assertEquals("kotlin podcasts", url.queryParameter("term"))
        assertEquals("25", url.queryParameter("limit"))
        assertTrue(!url.queryParameter("country").isNullOrBlank())
    }

    @Test
    fun `http errors and malformed json fail the search`() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))
        assertTrue(runCatching { client.search("x") }.isFailure)

        server.enqueue(MockResponse().setResponseCode(200).setBody("not json"))
        assertTrue(runCatching { client.search("x") }.isFailure)
    }

    @Test
    fun `a response over the byte cap fails before parsing`() = runTest {
        val body = "{\"results\":[]}" + " ".repeat(ItunesSearchClient.MAX_BODY_BYTES.toInt())
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))

        val error = runCatching { client.search("huge") }.exceptionOrNull()

        assertTrue(error is java.io.IOException)
    }
}