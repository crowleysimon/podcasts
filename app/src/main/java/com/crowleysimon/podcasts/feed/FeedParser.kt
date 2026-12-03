package com.crowleysimon.podcasts.feed

interface FeedParser {
    suspend fun parse(xml: String): ParsedPodcast
}
