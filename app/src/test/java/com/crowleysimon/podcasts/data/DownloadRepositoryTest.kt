package com.crowleysimon.podcasts.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownloadRepositoryTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var downloads: DownloadRepository
    private lateinit var context: Context

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        downloads = DownloadRepository(database.podcastDao(), clock, context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun seedEpisode(id: String, played: Boolean = false, playedAt: Long? = null): String {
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
                    played = played,
                    playedAt = playedAt,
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
        return podcastId
    }

    @Test
    fun `state transitions and progress are visible in the lists`() = runTest {
        seedEpisode("e1")
        downloads.markQueued("e1")
        downloads.markDownloading("e1")
        downloads.updateProgress("e1", 512, 2048)

        val downloading = downloads.observeDownloading().first().single()
        assertEquals(512L, downloading.episode.downloadedBytes)
        assertEquals(2048L, downloading.episode.downloadTotalBytes)

        val file = File(context.filesDir, "downloads/pod/e1.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(2048) { 1 })
        }
        downloads.markDownloaded("e1", file.absolutePath, 2048)
        assertEquals(2048L, downloads.totalDownloadedBytes())
        assertEquals("e1", downloads.observeDownloaded().first().single().episode.id)
        assertTrue(file.exists())
    }

    @Test
    fun `failed downloads are listed with their error and reset deletes the file`() = runTest {
        seedEpisode("e1")
        val file = File(context.filesDir, "downloads/pod/e1.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(10))
        }
        downloads.markFailed("e1", "HTTP 500")

        val failed = downloads.observeFailed().first().single()
        assertEquals("HTTP 500", failed.episode.downloadError)

        database.podcastDao().setDownloaded("e1", file.absolutePath, 10, 1)
        downloads.reset("e1")
        assertFalse(file.exists())
        val episode = downloads.getEpisode("e1")!!
        assertEquals(DownloadState.NONE.name, episode.downloadState)
        assertNull(episode.downloadPath)
        assertEquals(0L, episode.downloadedBytes)
        assertNull(episode.downloadTotalBytes)
    }

    @Test
    fun `played downloads are ordered oldest first`() = runTest {
        seedEpisode("old", played = true, playedAt = 1_000)
        seedEpisode("new", played = true, playedAt = 2_000)
        seedEpisode("unplayed")
        database.podcastDao().setDownloaded("old", "downloads/old.mp3", 10, 1)
        database.podcastDao().setDownloaded("new", "downloads/new.mp3", 10, 1)

        assertEquals(listOf("old", "new"), downloads.playedDownloadsOldestFirst().map { it.id })
    }

    @Test
    fun `delete podcast downloads removes the directory and resets rows`() = runTest {
        val podcastId = seedEpisode("e1")
        val directory = File(context.filesDir, "downloads/$podcastId").apply { mkdirs() }
        val file = File(directory, "e1.mp3").apply { writeBytes(ByteArray(10)) }
        downloads.markDownloaded("e1", file.absolutePath, 10)

        downloads.deletePodcastDownloads(podcastId)

        assertFalse(directory.exists())
        assertEquals(DownloadState.NONE.name, downloads.getEpisode("e1")!!.downloadState)
    }
}
