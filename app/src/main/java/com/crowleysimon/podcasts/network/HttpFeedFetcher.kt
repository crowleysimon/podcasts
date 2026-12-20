package com.crowleysimon.podcasts.network

import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody

@Singleton
class HttpFeedFetcher @Inject constructor(
    private val client: OkHttpClient,
    private val log: DiagnosticLog = DiagnosticLog.NoOp,
) : FeedFetcher {
    override suspend fun fetch(url: String, etag: String?, lastModified: String?): FetchResult =
        withContext(Dispatchers.IO) {
            val request = Request.Builder()
                .url(url)
                .header(
                    "Accept",
                    "application/rss+xml, application/atom+xml, application/xml, text/xml, */*",
                )
                .apply {
                    if (!etag.isNullOrBlank()) header("If-None-Match", etag)
                    if (!lastModified.isNullOrBlank()) header("If-Modified-Since", lastModified)
                }
                .build()
            try {
                client.newCall(request).execute().use { response ->
                    log.info(
                        "http",
                        "GET ${request.url} -> HTTP ${response.code} " +
                            "(bytes=${response.body.contentLength()}, type=${response.body.contentType()}, " +
                            "final=${response.request.url})",
                    )
                    FetchResult(
                        status = response.code,
                        body = if (response.code == 304) null else response.body.readCapped(MAX_BODY_BYTES),
                        etag = response.header("ETag"),
                        lastModified = response.header("Last-Modified"),
                    )
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (throwable: Throwable) {
                log.error("http", "GET ${request.url} failed", throwable)
                throw throwable
            }
        }

    private fun ResponseBody.readCapped(limit: Long): String {
        val source = source()
        if (source.request(limit + 1)) {
            throw IOException("Feed is too large (over ${limit / (1024 * 1024)} MB)")
        }
        return source.readString(contentType()?.charset() ?: Charsets.UTF_8)
    }

    companion object {
        const val MAX_BODY_BYTES: Long = 25L * 1024 * 1024
    }
}
