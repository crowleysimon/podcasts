package com.crowleysimon.podcasts.notifications

interface EpisodeNotifier {
    fun notifyDigest(newEpisodes: Int, podcastCount: Int)
}
