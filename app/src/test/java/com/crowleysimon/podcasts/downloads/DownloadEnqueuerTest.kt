package com.crowleysimon.podcasts.downloads

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownloadEnqueuerTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var downloads: DownloadRepository
    private lateinit var scheduler: RecordingScheduler
    private lateinit var enqueuer: DownloadEnqueuer
    private lateinit var context: Context

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class RecordingScheduler : DownloadScheduler {
        val enqueued = mutableListOf<Pair<String, Boolean>>()
        val cancelled = mutableListOf<String>()

        override fun enqueue(episodeId: String, expedited: Boolean) {
            enqueued += episodeId to expedited
        }

        override fun cancel(episodeId: String) {
            cancelled += episodeId
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        downloads = DownloadRepository(database.podcastDao(), clock, context)
        scheduler = RecordingScheduler()
        enqueuer = DownloadEnqueuer(downloads, scheduler)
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
    fun `enqueue skips an episode that is already downloading`() = runTest {
        seedEpisode("e1")
        downloads.markDownloading("e1")

        enqueuer.enqueue("e1", expedited = true)

        assertEquals(DownloadState.DOWNLOADING.name, downloads.getEpisode("e1")!!.downloadState)
        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun `enqueue skips an episode that is already queued`() = runTest {
        seedEpisode("e1")
        downloads.markQueued("e1")
        val queuedAt = downloads.getEpisode("e1")!!.updatedAt

        enqueuer.enqueue("e1", expedited = false)

        assertEquals(DownloadState.QUEUED.name, downloads.getEpisode("e1")!!.downloadState)
        assertEquals(queuedAt, downloads.getEpisode("e1")!!.updatedAt)
        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun `enqueue marks and schedules a new episode`() = runTest {
        seedEpisode("e1")

        enqueuer.enqueue("e1", expedited = true)

        assertEquals(DownloadState.QUEUED.name, downloads.getEpisode("e1")!!.downloadState)
        assertEquals(listOf("e1" to true), scheduler.enqueued)
    }
}
