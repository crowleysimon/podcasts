package com.crowleysimon.podcasts.network

import java.io.IOException
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SecureRedirectInterceptorTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun client(): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor(SecureRedirectInterceptor())
        .addInterceptor { chain ->
            chain.proceed(
                chain.request().newBuilder()
                    .url(
                        chain.request().url.newBuilder()
                            .scheme(server.url("/").scheme)
                            .host(server.hostName)
                            .port(server.port)
                            .build(),
                    )
                    .build(),
            )
        }
        .build()

    @Test
    fun `an https request that redirects to http is rejected`() {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/plain")))
        server.enqueue(MockResponse().setResponseCode(200).setBody("plain"))

        val failure = runCatching {
            client().newCall(Request.Builder().url("https://example.com/secure").build()).execute()
        }.exceptionOrNull()

        assertTrue("expected an IOException, got $failure", failure is IOException)
        assertTrue(failure!!.message.orEmpty().contains("http://"))
    }

    @Test
    fun `an http request that redirects to http is allowed`() {
        server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", server.url("/plain")))
        server.enqueue(MockResponse().setResponseCode(200).setBody("plain"))

        client().newCall(Request.Builder().url(server.url("/start")).build()).execute().use { response ->
            assertTrue(response.isSuccessful)
        }
        assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
    }

    @Test
    fun `an intermediate downgrade is rejected even when the final hop is https`() {
        val original = Request.Builder().url("https://example.com/a").build()
        val downgraded = Request.Builder().url("http://example.com/a").build()
        val secure = Request.Builder().url("https://example.com/b").build()
        val response = Response.Builder()
            .request(secure)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body("ok".toResponseBody())
            .priorResponse(
                Response.Builder()
                    .request(downgraded)
                    .protocol(Protocol.HTTP_1_1)
                    .code(302)
                    .message("Found")
                    .priorResponse(
                        Response.Builder()
                            .request(original)
                            .protocol(Protocol.HTTP_1_1)
                            .code(302)
                            .message("Found")
                            .build(),
                    )
                    .build(),
            )
            .build()

        val failure = runCatching { rejectInsecureRedirect(original, response) }.exceptionOrNull()

        assertTrue("expected an IOException, got $failure", failure is IOException)
        assertTrue(failure!!.message.orEmpty().contains("http://"))
    }

    @Test
    fun `a secure redirect chain is allowed`() {
        val original = Request.Builder().url("https://example.com/a").build()
        val redirect = Request.Builder().url("https://example.com/b").build()
        val response = Response.Builder()
            .request(redirect)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body("ok".toResponseBody())
            .priorResponse(
                Response.Builder()
                    .request(original)
                    .protocol(Protocol.HTTP_1_1)
                    .code(302)
                    .message("Found")
                    .build(),
            )
            .build()

        rejectInsecureRedirect(original, response)

        assertTrue(response.isSuccessful)
    }
}
