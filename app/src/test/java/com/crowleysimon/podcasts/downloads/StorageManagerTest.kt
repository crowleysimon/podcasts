package com.crowleysimon.podcasts.downloads

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class StorageManagerTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var downloads: DownloadRepository
    private lateinit var storage: StorageManager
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
        storage = StorageManager(downloads, context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun seedDownload(
        id: String,
        bytes: Int,
        played: Boolean,
        playedAt: Long?,
    ): String {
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
        val directory = File(context.filesDir, "downloads/$podcastId").apply { mkdirs() }
        val file = File(directory, "$id.mp3").apply { writeBytes(ByteArray(bytes)) }
        downloads.markDownloaded(id, file.absolutePath, bytes.toLong())
        return podcastId
    }

    @Test
    fun `cap deletes played downloads oldest first and never unplayed`() = runTest {
        seedDownload("old", bytes = 600, played = true, playedAt = 1_000)
        seedDownload("new", bytes = 600, played = true, playedAt = 2_000)
        seedDownload("unplayed", bytes = 600, played = false, playedAt = null)
        val oldPath = downloads.getEpisode("old")!!.downloadPath!!
        val newPath = downloads.getEpisode("new")!!.downloadPath!!

        val stillOver = storage.enforceCap(capBytes = 1_300)

        assertFalse(stillOver)
        assertEquals(1_200L, downloads.totalDownloadedBytes())
        assertEquals(DownloadState.NONE.name, downloads.getEpisode("old")!!.downloadState)
        assertFalse(File(oldPath).exists())
        assertEquals(DownloadState.DOWNLOADED.name, downloads.getEpisode("new")!!.downloadState)
        assertTrue(File(newPath).exists())
        assertEquals(DownloadState.DOWNLOADED.name, downloads.getEpisode("unplayed")!!.downloadState)
    }

    @Test
    fun `cap under the limit is a no-op`() = runTest {
        seedDownload("played", bytes = 600, played = true, playedAt = 1_000)
        val path = downloads.getEpisode("played")!!.downloadPath!!

        val stillOver = storage.enforceCap(capBytes = 1_000)

        assertFalse(stillOver)
        assertEquals(DownloadState.DOWNLOADED.name, downloads.getEpisode("played")!!.downloadState)
        assertTrue(File(path).exists())
    }

    @Test
    fun `cap reports paused when only unplayed downloads remain`() = runTest {
        seedDownload("unplayed", bytes = 600, played = false, playedAt = null)
        val path = downloads.getEpisode("unplayed")!!.downloadPath!!

        assertTrue(storage.enforceCap(capBytes = 100))
        assertTrue(storage.isOverCap(capBytes = 100))
        assertEquals(DownloadState.DOWNLOADED.name, downloads.getEpisode("unplayed")!!.downloadState)
        assertTrue(File(path).exists())
    }

    @Test
    fun `reconcile resets missing files and deletes orphans`() = runTest {
        val podcastId = seedDownload("present", bytes = 10, played = false, playedAt = null)
        seedDownload("missing", bytes = 10, played = false, playedAt = null)
        File(downloads.getEpisode("missing")!!.downloadPath!!).delete()
        val orphan = File(context.filesDir, "downloads/$podcastId/orphan.mp3").apply { writeBytes(ByteArray(5)) }

        storage.reconcile()

        assertEquals(DownloadState.DOWNLOADED.name, downloads.getEpisode("present")!!.downloadState)
        assertEquals(DownloadState.NONE.name, downloads.getEpisode("missing")!!.downloadState)
        assertFalse(orphan.exists())
    }

    @Test
    fun `reconcile keeps the part file of an in-flight download`() = runTest {
        val podcastId = seedDownload("active", bytes = 10, played = false, playedAt = null)
        val part = File(context.filesDir, "downloads/$podcastId/active.mp3.part").apply {
            writeBytes(ByteArray(5))
        }
        downloads.markQueued("active")

        storage.reconcile(activeWorkIds = setOf("active"))

        assertTrue(part.exists())
    }

    @Test
    fun `auto cleanup resets a played download`() = runTest {
        seedDownload("e1", bytes = 10, played = true, playedAt = 1_000)
        val path = downloads.getEpisode("e1")!!.downloadPath!!

        storage.autoCleanup("e1")

        assertFalse(File(path).exists())
        assertEquals(DownloadState.NONE.name, downloads.getEpisode("e1")!!.downloadState)
    }
}
