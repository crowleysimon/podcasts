package com.crowleysimon.podcasts.network

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CappedResponseBodyTest {
    @Test
    fun `accepts exactly at the byte limit and fails one byte over`() {
        val atLimit = ByteArray(1024) { 'a'.code.toByte() }
            .toResponseBody("text/plain; charset=utf-8".toMediaType())

        assertEquals(1024, atLimit.readCapped(1024, "Test response").length)

        val overLimit = ("x".repeat(1025)).toResponseBody()
        val error = runCatching { overLimit.readCapped(1024, "Test response") }.exceptionOrNull()
        assertTrue(error is java.io.IOException)
        assertTrue(error!!.message!!.contains("over 1024 bytes"))
    }

    @Test
    fun `decodes using the advertised charset and does not require content length`() {
        val text = "Chapitre café"
        val bytes = text.toByteArray(Charsets.UTF_16LE)
        val body = object : ResponseBody() {
            override fun contentType() = "application/json; charset=utf-16le".toMediaType()
            override fun contentLength(): Long = -1
            override fun source(): BufferedSource = Buffer().write(bytes)
        }

        assertEquals(text, body.readCapped(bytes.size.toLong(), "Test response"))
    }
}
