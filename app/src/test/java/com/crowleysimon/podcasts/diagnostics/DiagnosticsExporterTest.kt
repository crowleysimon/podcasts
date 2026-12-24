package com.crowleysimon.podcasts.diagnostics

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.testSettingsStore
import java.io.File
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DiagnosticsExporterTest {
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var settings: SettingsStore
    private lateinit var log: FileDiagnosticLog
    private lateinit var connection: PlaybackConnection
    private lateinit var exporter: DiagnosticsExporter
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val clock = Clock.fixed(Instant.parse("2026-12-21T10:15:30Z"), ZoneId.of("UTC"))
    private lateinit var logDirectory: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        settings = testSettingsStore(context, scope)
        logDirectory = File(context.filesDir, "diagnostics-export-test-${System.nanoTime()}")
        log = FileDiagnosticLog(context, clock, directory = logDirectory)
        connection = PlaybackConnection(context, scope)
        exporter = DiagnosticsExporter(
            context = context,
            log = log,
            podcasts = PodcastRepository(database.podcastDao(), clock),
            downloads = DownloadRepository(database.podcastDao(), clock, context),
            settings = settings,
            queue = QueueRepository(database.podcastDao(), clock),
            connection = connection,
            clock = clock,
        )
    }

    @After
    fun tearDown() {
        connection.release()
        scope.cancel()
        database.close()
        logDirectory.deleteRecursively()
    }

    @Test
    fun `entire report redacts private and malformed urls including raw logs`() = runBlocking {
        val podcasts = PodcastRepository(database.podcastDao(), clock)
        val podcastId = podcasts.addPodcast(
            "Private Show",
            "https://alice:feed-password@private.example/feed.xml?token=subscription-secret#private",
            null, null, null, null,
        )
        val downloads = DownloadRepository(database.podcastDao(), clock, context)
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = "private-episode",
                    podcastId = podcastId,
                    guid = "private-guid",
                    title = "Private Episode",
                    descriptionHtml = null,
                    link = null,
                    audioUrl = "https://bob:audio-password@cdn.example/episode.mp3?X-Amz-Signature=audio-secret#fragment",
                    audioLengthBytes = null,
                    audioMimeType = "audio/mpeg",
                    durationSeconds = 600,
                    publishedAt = clock.millis(),
                    imageUrl = null,
                    seasonNumber = null,
                    episodeNumber = null,
                    chaptersUrl = null,
                    played = false,
                    playedAt = null,
                    playbackPositionMs = 0,
                    lastPlayedAt = null,
                    speedOverride = null,
                    downloadState = DownloadState.FAILED.name,
                    downloadPath = null,
                    downloadedBytes = 0,
                    downloadTotalBytes = null,
                    downloadError = "redirect=https://reset.example/audio?signature=redirect-secret",
                    firstSeenAt = clock.millis(),
                    updatedAt = clock.millis(),
                ),
            ),
        )
        database.podcastDao().upsertPodcast(
            database.podcastDao().getPodcast(podcastId)!!.copy(
                errorMessage = "bad=https://user:pw@broken.example/%ZZ?token=malformed-secret",
            ),
        )
        log.info("download", "content://media/external/private/item and https://signed.example/a?sig=event-secret")
        downloads.markFailed("private-episode", "failure=https://edge.example/a?sig=download-secret")

        val report = exporter.generate()

        assertTrue(report.contains("feedUrl=https://private.example/feed.xml"))
        assertTrue(report.contains("audioUrl=https://cdn.example/episode.mp3"))
        assertTrue(report.contains("<redacted-url>"))
        listOf(
            "alice", "feed-password", "subscription-secret", "bob", "audio-password",
            "audio-secret", "redirect-secret", "download-secret", "event-secret",
            "malformed-secret", "user:pw", "X-Amz-Signature", "content://media",
        ).forEach { leaked -> assertTrue("report leaked $leaked", leaked !in report) }
        assertFalse("signature=" in report)
        assertFalse("token=" in report)
    }

    @Test
    fun `report includes device state settings failing shows and event log`() = runBlocking {
        val podcasts = PodcastRepository(database.podcastDao(), clock)
        val podcastId = podcasts.addPodcast(
            "Broken Show",
            "https://broken.example/feed.xml",
            null,
            null,
            null,
            null,
        )
        database.podcastDao().upsertPodcast(
            database.podcastDao().getPodcast(podcastId)!!.copy(
                lastResult = "error",
                errorMessage = "HTTP 503",
                lastFetchedAt = clock.millis(),
            ),
        )
        val downloads = DownloadRepository(database.podcastDao(), clock, context)
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = "episode-1",
                    podcastId = podcastId,
                    guid = "guid-1",
                    title = "Failed Episode",
                    descriptionHtml = null,
                    link = null,
                    audioUrl = "https://broken.example/episode-1.mp3",
                    audioLengthBytes = null,
                    audioMimeType = "audio/mpeg",
                    durationSeconds = 600,
                    publishedAt = clock.millis(),
                    imageUrl = null,
                    seasonNumber = null,
                    episodeNumber = null,
                    chaptersUrl = null,
                    played = false,
                    playedAt = null,
                    playbackPositionMs = 0,
                    lastPlayedAt = null,
                    speedOverride = null,
                    downloadState = DownloadState.QUEUED.name,
                    downloadPath = null,
                    downloadedBytes = 0,
                    downloadTotalBytes = null,
                    downloadError = null,
                    firstSeenAt = clock.millis(),
                    updatedAt = clock.millis(),
                ),
            ),
        )
        downloads.markFailed("episode-1", "HTTP 404")
        QueueRepository(database.podcastDao(), clock).enqueue("episode-1")
        settings.setRefreshIntervalMinutes(120)
        settings.setWifiOnly(true)
        settings.setDefaultSpeed(1.25f)
        log.error("refresh", "Refresh failed for Broken Show", IOException("connection reset"))

        val report = exporter.generate()

        assertTrue(report.contains("=== Podcasts diagnostics ==="))
        assertTrue(report.contains("Generated: 2026-12-21T10:15:30Z"))
        assertTrue(report.contains("App:"))
        assertTrue(report.contains("Device:"))
        assertTrue(report.contains("refreshIntervalMinutes=120"))
        assertTrue(report.contains("wifiOnly=true"))
        assertTrue(report.contains("defaultSpeed=1.25"))
        assertTrue(report.contains("Subscriptions (1):"))
        assertTrue(report.contains("Broken Show"))
        assertTrue(report.contains("feedUrl=https://broken.example/feed.xml"))
        assertTrue(report.contains("lastResult=error"))
        assertTrue(report.contains("errorMessage=HTTP 503"))
        assertTrue(report.contains("Failed downloads (1):"))
        assertTrue(report.contains("Failed Episode"))
        assertTrue(report.contains("error=HTTP 404"))
        assertTrue(report.contains("Queue (1):"))
        assertTrue(report.contains("Failed Episode"))
        assertTrue(report.contains("Event log:"))
        assertTrue(report.contains("ERROR [refresh] Refresh failed for Broken Show"))
        assertTrue(report.contains("IOException: connection reset"))
    }
}
