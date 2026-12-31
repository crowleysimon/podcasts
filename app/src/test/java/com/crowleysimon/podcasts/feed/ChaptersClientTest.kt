package com.crowleysimon.podcasts.feed

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ChaptersClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: HttpChaptersClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = HttpChaptersClient(OkHttpClient())
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun `sorts, dedupes and names blank chapters`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "version": "1.2.0",
                  "chapters": [
                    { "startTime": 30.5, "title": "Second", "img": "https://example.com/2.png" },
                    { "startTime": 0, "title": "" },
                    { "startTime": 30.5, "title": "Duplicate" },
                    { "title": "No start" },
                    { "startTime": 75.25, "title": "Third" }
                  ]
                }
                """.trimIndent(),
            ),
        )

        val chapters = client.fetch(server.url("/chapters.json").toString())

        assertEquals(3, chapters.size)
        assertEquals(listOf(0L, 30_500L, 75_250L), chapters.map { it.startMs })
        assertEquals("Chapter 1", chapters[0].title)
        assertEquals("Second", chapters[1].title)
        assertEquals("https://example.com/2.png", chapters[1].imageUrl)
    }

    @Test
    fun `http errors fail the fetch`() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        assertTrue(runCatching { client.fetch(server.url("/missing.json").toString()) }.isFailure)
    }

    @Test
    fun `a response over the byte cap fails before parsing`() = runTest {
        val body = "{\"chapters\":[]}" + " ".repeat(HttpChaptersClient.MAX_BODY_BYTES.toInt())
        server.enqueue(MockResponse().setResponseCode(200).setBody(body))

        val error = runCatching { client.fetch(server.url("/huge.json").toString()) }.exceptionOrNull()

        assertTrue(error is java.io.IOException)
    }

    @Test
    fun `a malformed body fails the fetch`() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"chapters": [{"startTime": 1"""),
        )

        assertTrue(runCatching { client.fetch(server.url("/broken.json").toString()) }.isFailure)
    }
}
