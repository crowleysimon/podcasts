package com.crowleysimon.podcasts.playback

import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.network.FeedUrl

internal suspend fun EpisodeRepository.playableEpisode(episodeId: String): EpisodeEntity? {
    val episode = getEpisode(episodeId) ?: return null
    return episode.takeIf { FeedUrl.isHttps(it.audioUrl) }
}
