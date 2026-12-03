package com.crowleysimon.podcasts.downloads

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.network.NetworkStatus
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.testSettingsStore
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AutoDownloadEnqueuerTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var episodes: EpisodeRepository
    private lateinit var podcasts: PodcastRepository
    private lateinit var downloads: DownloadRepository
    private lateinit var storage: StorageManager
    private lateinit var settings: SettingsStore

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class RecordingScheduler : DownloadScheduler {
        val enqueued = mutableListOf<String>()

        override fun enqueue(episodeId: String, expedited: Boolean) {
            enqueued += episodeId
        }

        override fun cancel(episodeId: String) = Unit
    }

    private class FakeNetwork(var unmetered: Boolean = true) : NetworkStatus {
        override fun isUnmetered(): Boolean = unmetered
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        episodes = EpisodeRepository(database.podcastDao(), clock)
        podcasts = PodcastRepository(database.podcastDao(), clock)
        downloads = DownloadRepository(database.podcastDao(), clock, context)
        storage = StorageManager(downloads, context)
        settings = testSettingsStore(context, scope)
    }

    @After
    fun tearDown() {
        database.close()
        scope.cancel()
    }

    private suspend fun autoDownloadPodcast(): PodcastEntity {
        val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
        podcasts.setAutoDownload(podcastId, true)
        return podcasts.getPodcast(podcastId)!!
    }

    private suspend fun seedEpisode(
        podcastId: String,
        id: String,
        downloadedBytes: Int = 0,
        played: Boolean = false,
        publishedAt: Long = 1_000,
    ) {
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
                    durationSeconds = 600,
                    publishedAt = publishedAt,
                    imageUrl = null,
                    seasonNumber = null,
                    episodeNumber = null,
                    chaptersUrl = null,
                    played = played,
                    playedAt = if (played) 1_000 else null,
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
        if (downloadedBytes > 0) {
            downloads.markDownloaded(id, "/tmp/$id.mp3", downloadedBytes.toLong())
        }
    }

    private fun enqueuer(scheduler: RecordingScheduler, unmetered: Boolean = true) =
        AutoDownloadEnqueuer(
            episodes,
            storage,
            settings,
            DownloadEnqueuer(downloads, scheduler),
            FakeNetwork(unmetered),
        )

    @Test
    fun `cap lowered below played downloads does not pause auto-download`() = runTest {
        val podcast = autoDownloadPodcast()
        seedEpisode(podcast.id, "played", downloadedBytes = 600, played = true)
        seedEpisode(podcast.id, "new")
        settings.setStorageCapBytes(100)
        val scheduler = RecordingScheduler()

        enqueuer(scheduler).enqueue(podcast, listOf("new"))

        assertEquals(listOf("new"), scheduler.enqueued)
    }

    @Test
    fun `cap exceeded with only unplayed downloads pauses auto-download`() = runTest {
        val podcast = autoDownloadPodcast()
        seedEpisode(podcast.id, "unplayed", downloadedBytes = 600)
        seedEpisode(podcast.id, "new")
        settings.setStorageCapBytes(100)
        val scheduler = RecordingScheduler()

        enqueuer(scheduler).enqueue(podcast, listOf("new"))

        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun `auto-download off enqueues nothing`() = runTest {
        val podcastId = podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
        podcasts.setAutoDownload(podcastId, false)
        val podcast = podcasts.getPodcast(podcastId)!!
        seedEpisode(podcast.id, "new")
        val scheduler = RecordingScheduler()

        enqueuer(scheduler).enqueue(podcast, listOf("new"))

        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun `played and queued episodes are skipped`() = runTest {
        val podcast = autoDownloadPodcast()
        seedEpisode(podcast.id, "played", played = true)
        seedEpisode(podcast.id, "queued")
        downloads.markQueued("queued")
        seedEpisode(podcast.id, "fresh")
        val scheduler = RecordingScheduler()

        enqueuer(scheduler).enqueue(podcast, listOf("played", "queued", "fresh"))

        assertEquals(listOf("fresh"), scheduler.enqueued)
    }

    @Test
    fun `only the newest configured count is enqueued`() = runTest {
        val podcast = autoDownloadPodcast()
        podcasts.setAutoDownloadCount(podcast.id, 2)
        val updated = podcasts.getPodcast(podcast.id)!!
        seedEpisode(podcast.id, "oldest", publishedAt = 1_000)
        seedEpisode(podcast.id, "middle", publishedAt = 2_000)
        seedEpisode(podcast.id, "newest", publishedAt = 3_000)
        val scheduler = RecordingScheduler()

        enqueuer(scheduler).enqueue(updated, listOf("oldest", "middle", "newest"))

        assertEquals(listOf("newest", "middle"), scheduler.enqueued)
    }

    @Test
    fun `wifi only pauses auto-download on a metered network`() = runTest {
        val podcast = autoDownloadPodcast()
        seedEpisode(podcast.id, "new")
        settings.setWifiOnly(true)
        val scheduler = RecordingScheduler()

        enqueuer(scheduler, unmetered = false).enqueue(podcast, listOf("new"))

        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun `wifi only allows auto-download on an unmetered network`() = runTest {
        val podcast = autoDownloadPodcast()
        seedEpisode(podcast.id, "new")
        settings.setWifiOnly(true)
        val scheduler = RecordingScheduler()

        enqueuer(scheduler, unmetered = true).enqueue(podcast, listOf("new"))

        assertEquals(listOf("new"), scheduler.enqueued)
    }
}
