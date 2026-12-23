package com.crowleysimon.podcasts.network

import java.io.IOException
import okhttp3.ResponseBody

/**
 * Materialises at most [limit] bytes, using the charset advertised by the response.
 * One extra byte is requested so an exactly-at-limit body remains valid while a
 * larger streaming body fails without first being held in memory.
 */
internal fun ResponseBody.readCapped(limit: Long, description: String): String {
    require(limit >= 0) { "Response byte limit must not be negative" }
    val source = source()
    if (source.request(limit + 1)) {
        val readableLimit = if (limit % (1024L * 1024) == 0L) {
            "${limit / (1024 * 1024)} MB"
        } else {
            "$limit bytes"
        }
        throw IOException("$description is too large (over $readableLimit)")
    }
    return source.readString(contentType()?.charset() ?: Charsets.UTF_8)
}
