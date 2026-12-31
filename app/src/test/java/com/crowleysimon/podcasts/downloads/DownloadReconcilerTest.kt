package com.crowleysimon.podcasts.downloads

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.testing.testSettingsStore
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
class DownloadReconcilerTest {
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var downloads: DownloadRepository
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var storage: StorageManager
    private val clock = Clock.fixed(Instant.parse("2026-12-23T10:00:00Z"), ZoneId.of("UTC"))

    private class FakeWorkInspector : DownloadWorkInspector {
        val states = mutableMapOf<String, DownloadWorkStatus>()
        val queries = mutableListOf<String>()
        var failure: Throwable? = null

        override suspend fun statusFor(episodeId: String): DownloadWorkStatus {
            queries += episodeId
            failure?.let { throw it }
            return states[episodeId] ?: DownloadWorkStatus.INACTIVE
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
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
        storage = StorageManager(downloads, context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private fun reconciler(work: DownloadWorkInspector) = DownloadReconciler(
        downloads = downloads,
        work = work,
        storage = storage,
        settings = testSettingsStore(context, kotlinx.coroutines.Job().let {
            kotlinx.coroutines.CoroutineScope(it + kotlinx.coroutines.Dispatchers.Unconfined)
        }),
    )

    private suspend fun seed(id: String, state: DownloadState) {
        val podcastId = podcasts.addPodcast("Show $id", "https://example.com/$id/feed", null, null, null, null)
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
                    audioMimeType = "audio/mpeg",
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
                    downloadState = state.name,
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

    private fun partFile(id: String): File {
        val episode = kotlinx.coroutines.runBlocking { downloads.getEpisode(id)!! }
        return File(context.filesDir, "downloads/${episode.podcastId}/$id.mp3.part").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(10))
        }
    }

    @Test
    fun `restart before Downloads resets stale downloading and removes its partial file`() = runTest {
        seed("stale", DownloadState.DOWNLOADING)
        val part = partFile("stale")
        val work = FakeWorkInspector()

        reconciler(work).reconcileAndEnforceCap()

        assertEquals(listOf("stale"), work.queries)
        assertEquals(DownloadState.NONE.name, downloads.getEpisode("stale")!!.downloadState)
        assertFalse(part.exists())
    }

    @Test
    fun `enqueued work stays queued and running work stays downloading without requeueing`() = runTest {
        seed("waiting", DownloadState.DOWNLOADING)
        seed("active", DownloadState.QUEUED)
        val waitingPart = partFile("waiting")
        val activePart = partFile("active")
        val work = FakeWorkInspector().apply {
            states["waiting"] = DownloadWorkStatus.ENQUEUED
            states["active"] = DownloadWorkStatus.RUNNING
        }

        reconciler(work).reconcileAndEnforceCap()

        assertEquals(DownloadState.QUEUED.name, downloads.getEpisode("waiting")!!.downloadState)
        assertEquals(DownloadState.DOWNLOADING.name, downloads.getEpisode("active")!!.downloadState)
        assertTrue(waitingPart.exists())
        assertTrue(activePart.exists())
        assertEquals(setOf("waiting", "active"), work.queries.toSet())
    }

    @Test
    fun `cancelled work is stale and its partial file is removed`() = runTest {
        seed("cancelled", DownloadState.QUEUED)
        val part = partFile("cancelled")

        reconciler(FakeWorkInspector()).reconcileAndEnforceCap()

        assertEquals(DownloadState.NONE.name, downloads.getEpisode("cancelled")!!.downloadState)
        assertFalse(part.exists())
    }

    @Test
    fun `work query failure leaves rows and partial files untouched`() = runTest {
        seed("unknown", DownloadState.DOWNLOADING)
        val part = partFile("unknown")
        val work = FakeWorkInspector().apply { failure = IllegalStateException("WorkManager unavailable") }

        assertTrue(runCatching { reconciler(work).reconcileAndEnforceCap() }.isFailure)

        assertEquals(DownloadState.DOWNLOADING.name, downloads.getEpisode("unknown")!!.downloadState)
        assertTrue(part.exists())
    }

    @Test
    fun `startup reconciliation retains storage cap behavior`() = runTest {
        seed("played", DownloadState.DOWNLOADED)
        seed("unplayed", DownloadState.DOWNLOADED)
        val playedFile = downloadedFile("played", 600)
        downloadedFile("unplayed", 600)
        episodes.setPlayed("played", true)
        val settings = testSettingsStore(context, backgroundScope)
        settings.setStorageCapBytes(700)
        val reconciler = DownloadReconciler(downloads, FakeWorkInspector(), storage, settings)

        reconciler.reconcileAndEnforceCap()

        assertEquals(DownloadState.NONE.name, downloads.getEpisode("played")!!.downloadState)
        assertFalse(playedFile.exists())
        assertEquals(DownloadState.DOWNLOADED.name, downloads.getEpisode("unplayed")!!.downloadState)
    }

    private suspend fun downloadedFile(id: String, bytes: Int): File {
        val episode = downloads.getEpisode(id)!!
        return File(context.filesDir, "downloads/${episode.podcastId}/$id.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(bytes))
            downloads.markDownloaded(id, absolutePath, bytes.toLong())
        }
    }
}
