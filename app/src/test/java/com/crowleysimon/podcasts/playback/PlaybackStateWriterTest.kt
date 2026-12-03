package com.crowleysimon.podcasts.playback

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaybackStateWriterTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var episodes: EpisodeRepository

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        episodes = EpisodeRepository(database.podcastDao(), clock)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun seedEpisode(id: String) {
        val podcasts = PodcastRepository(database.podcastDao(), clock)
        val podcastId = podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = id,
                    podcastId = podcastId,
                    guid = id,
                    title = id,
                    descriptionHtml = null,
                    link = null,
                    audioUrl = "https://example.com/$id.mp3",
                    audioLengthBytes = null,
                    audioMimeType = null,
                    durationSeconds = null,
                    publishedAt = 1_000,
                    imageUrl = null,
                    seasonNumber = null,
                    episodeNumber = null,
                    chaptersUrl = null,
                    played = false,
                    playedAt = null,
                    playbackPositionMs = 0,
                    lastPlayedAt = null,
                    speedOverride = null,
                    downloadState = DownloadState.NONE.name,
                    downloadPath = null,
                    downloadedBytes = 0,
                    downloadTotalBytes = null,
                    downloadError = null,
                    firstSeenAt = 1_000,
                    updatedAt = 1_000,
                ),
            ),
        )
    }

    @Test
    fun `periodic writes persist the position`() = runTest {
        seedEpisode("e1")
        val writer = PlaybackStateWriter(episodes, clock, backgroundScope, intervalMs = 10_000)

        writer.start { PlaybackSnapshot("e1", 42_000, 600_000, isPlaying = true) }
        advanceTimeBy(10_000)
        runCurrent()

        assertEquals(42_000L, episodes.getEpisode("e1")!!.playbackPositionMs)
        writer.stop()
    }

    @Test
    fun `paused snapshots are not written periodically`() = runTest {
        seedEpisode("e1")
        val writer = PlaybackStateWriter(episodes, clock, backgroundScope, intervalMs = 10_000)

        writer.start { PlaybackSnapshot("e1", 42_000, 600_000, isPlaying = false) }
        advanceTimeBy(30_000)
        runCurrent()

        assertEquals(0L, episodes.getEpisode("e1")!!.playbackPositionMs)
        assertNull(episodes.getEpisode("e1")!!.lastPlayedAt)
        writer.stop()
    }

    @Test
    fun `zero positions are skipped and stop cancels the loop`() = runTest {
        seedEpisode("e1")
        val writer = PlaybackStateWriter(episodes, clock, backgroundScope, intervalMs = 10_000)

        writer.persist(PlaybackSnapshot("e1", 0, 600_000))
        assertNull(episodes.getEpisode("e1")!!.lastPlayedAt)

        writer.start { PlaybackSnapshot("e1", 42_000, 600_000, isPlaying = true) }
        writer.stop()
        advanceTimeBy(60_000)
        runCurrent()
        assertNull(episodes.getEpisode("e1")!!.lastPlayedAt)
    }
}
