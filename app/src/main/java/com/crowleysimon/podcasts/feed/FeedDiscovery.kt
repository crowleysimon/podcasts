package com.crowleysimon.podcasts.feed

import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.crowleysimon.podcasts.network.FeedFetcher
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import org.jsoup.Jsoup

data class DiscoveredFeed(val feedUrl: String, val parsed: ParsedPodcast)

@Singleton
class FeedDiscovery @Inject constructor(
    private val fetcher: FeedFetcher,
    private val parser: FeedParser,
    private val log: DiagnosticLog = DiagnosticLog.NoOp,
) {
    suspend fun discover(url: String): DiscoveredFeed? {
        val direct = fetchAndParseOrNull(url)
        if (direct != null) return DiscoveredFeed(url, direct)
        val html = fetchBodyOrNull(url) ?: return null
        val alternate = FeedAlternateProbe.findFeedUrl(html, url) ?: return null
        val parsed = fetchAndParseOrNull(alternate) ?: return null
        return DiscoveredFeed(alternate, parsed)
    }

    private suspend fun fetchAndParseOrNull(url: String): ParsedPodcast? =
        try {
            fetchAndParse(url)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            log.error("discovery", "Feed discovery failed for $url", throwable)
            null
        }

    private suspend fun fetchBodyOrNull(url: String): String? =
        try {
            fetcher.fetch(url, null, null).body
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            log.error("discovery", "Page fetch failed for $url", throwable)
            null
        }

    private suspend fun fetchAndParse(url: String): ParsedPodcast {
        val result = fetcher.fetch(url, null, null)
        if (result.status !in 200..299 || result.body == null) error("HTTP ${result.status}")
        return parser.parse(result.body)
    }
}

object FeedAlternateProbe {
    fun findFeedUrl(html: String, baseUrl: String): String? =
        Jsoup.parse(html, baseUrl).select("link[rel=alternate]").firstNotNullOfOrNull { link ->
            val type = link.attr("type").lowercase()
            if (type == "application/rss+xml" || type == "application/atom+xml") {
                link.absUrl("href").takeIf { it.isNotBlank() }
            } else {
                null
            }
        }
}
