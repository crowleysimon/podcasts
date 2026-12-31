package com.crowleysimon.podcasts.di

import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Request
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NetworkModuleTest {
    @Test
    fun `metadata calls are bounded while transfers have no whole-call deadline`() {
        val metadata = NetworkModule.provideOkHttpClient()
        val transfer = NetworkModule.provideTransferClient(metadata)

        assertEquals(60_000, metadata.callTimeoutMillis)
        assertEquals(0, transfer.callTimeoutMillis)
        assertEquals(15_000, transfer.connectTimeoutMillis)
        assertEquals(30_000, transfer.readTimeoutMillis)
        assertEquals(30_000, transfer.writeTimeoutMillis)
        assertNotSame(metadata, transfer)
        assertSame(metadata.connectionPool, transfer.connectionPool)
        assertSame(metadata.dispatcher, transfer.dispatcher)
    }

    @Test
    fun `transfer client retains application interceptors and user agent`() {
        val metadata = NetworkModule.provideOkHttpClient()
        val transfer = NetworkModule.provideTransferClient(metadata)

        assertEquals(metadata.interceptors, transfer.interceptors)
        assertTrue(metadata.interceptors.size >= 2)
    }

    @Test
    fun `slow transfer progress is not capped at sixty seconds`() = runBlocking {
        val server = MockWebServer().apply { start() }
        try {
            server.enqueue(
                MockResponse.Builder()
                    .body(Buffer().write(ByteArray(62)))
                    .throttleBody(1, 1, TimeUnit.SECONDS)
                    .build(),
            )
            val client = NetworkModule.provideTransferClient(NetworkModule.provideOkHttpClient())
                .newBuilder()
                .readTimeout(35, TimeUnit.SECONDS)
                .build()
            val startedAt = System.nanoTime()

            withContext(Dispatchers.IO) {
                client.newCall(Request.Builder().url(server.url("/slow.mp3")).build()).execute().use {
                    assertEquals(62, it.body.bytes().size)
                }
            }

            val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt)
            assertTrue("slow request finished too early: ${elapsedMs}ms", elapsedMs >= 60_000)
        } finally {
            server.close()
        }
    }

    @Test
    fun `stalled transfer still has a finite read timeout`() = runBlocking {
        val server = MockWebServer().apply { start() }
        try {
            server.enqueue(
                MockResponse.Builder()
                    .body(Buffer().write(ByteArray(2)))
                    .throttleBody(1, 5, TimeUnit.SECONDS)
                    .build(),
            )
            val client = NetworkModule.provideTransferClient(NetworkModule.provideOkHttpClient())
                .newBuilder()
                .readTimeout(100, TimeUnit.MILLISECONDS)
                .build()

            try {
                withContext(Dispatchers.IO) {
                    client.newCall(Request.Builder().url(server.url("/stalled.mp3")).build()).execute().use {
                        it.body.bytes()
                    }
                }
                fail("Expected a stalled read to time out")
            } catch (_: SocketTimeoutException) {
                // Expected: there is no whole-call deadline, but idle reads stay finite.
            }
        } finally {
            server.close()
        }
    }
}
