package com.crowleysimon.podcasts.work

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.ChapterRepository
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.EpisodeFilter
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.ParsedChapter
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.crowleysimon.podcasts.downloads.AutoDownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadEnqueuer
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.downloads.StorageManager
import com.crowleysimon.podcasts.feed.ChapterRefresher
import com.crowleysimon.podcasts.feed.ChaptersClient
import com.crowleysimon.podcasts.feed.FeedParser
import com.crowleysimon.podcasts.feed.ParsedEpisode
import com.crowleysimon.podcasts.feed.ParsedPodcast
import com.crowleysimon.podcasts.network.FeedFetcher
import com.crowleysimon.podcasts.network.FetchResult
import com.crowleysimon.podcasts.network.NetworkStatus
import com.crowleysimon.podcasts.notifications.EpisodeNotifier
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.RecordingLog
import com.crowleysimon.podcasts.testing.testSettingsStore
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RefreshRunnerTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private lateinit var settings: SettingsStore
    private val settingsScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class FakeFetcher : FeedFetcher {
        private val results = mutableMapOf<String, FetchResult>()
        var calls = 0

        fun set(url: String, result: FetchResult) {
            results[url] = result
        }

        override suspend fun fetch(url: String, etag: String?, lastModified: String?): FetchResult {
            calls++
            return results[url] ?: FetchResult(status = 500, body = null, etag = null, lastModified = null)
        }
    }

    private class FakeNetwork(var unmetered: Boolean = true) : NetworkStatus {
        override fun isUnmetered(): Boolean = unmetered
    }

    private class FakeParser : FeedParser {
        var feed: ParsedPodcast = ParsedPodcast("Parsed", null, null, null, null, emptyList())
        override suspend fun parse(xml: String): ParsedPodcast = feed
    }

    private class RecordingNotifier : EpisodeNotifier {
        val digests = mutableListOf<Pair<Int, Int>>()

        override fun notifyDigest(newEpisodes: Int, podcastCount: Int) {
            digests += newEpisodes to podcastCount
        }
    }

    private class FakeChaptersClient : ChaptersClient {
        override suspend fun fetch(url: String): List<ParsedChapter> = emptyList()
    }

    private class NoopDownloadScheduler : DownloadScheduler {
        override fun enqueue(episodeId: String, expedited: Boolean) = Unit
        override fun cancel(episodeId: String) = Unit
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
        settings = testSettingsStore(context, settingsScope)
    }

    @After
    fun tearDown() {
        settingsScope.cancel()
        database.close()
    }

    private fun runner(
        fetcher: FeedFetcher,
        parser: FeedParser,
        notifier: EpisodeNotifier,
        network: NetworkStatus = FakeNetwork(),
        log: DiagnosticLog = DiagnosticLog.NoOp,
    ): RefreshRunner {
        val chapterRefresher = ChapterRefresher(
            episodes = episodes,
            chapters = ChapterRepository(database.podcastDao(), clock),
            client = FakeChaptersClient(),
            clock = clock,
        )
        val downloadRepository = DownloadRepository(database.podcastDao(), clock, ApplicationProvider.getApplicationContext())
        val storage = StorageManager(downloadRepository, ApplicationProvider.getApplicationContext())
        val enqueuer = DownloadEnqueuer(downloadRepository, NoopDownloadScheduler())
        val autoDownload = AutoDownloadEnqueuer(episodes, storage, settings, enqueuer, network)
        return RefreshRunner(
            podcasts,
            episodes,
            fetcher,
            parser,
            notifier,
            settings,
            chapterRefresher,
            autoDownload,
            network,
            clock,
            log,
        )
    }

    private fun episode(guid: String, title: String, publishedAt: Long) = ParsedEpisode(
        guid = guid,
        title = title,
        descriptionHtml = "<p>$title</p>",
        link = "https://example.com/$guid",
        audioUrl = "https://example.com/$guid.mp3",
        audioLengthBytes = 1_000,
        audioMimeType = "audio/mpeg",
        durationSeconds = 600,
        publishedAt = publishedAt,
        imageUrl = null,
        seasonNumber = null,
        episodeNumber = null,
        chaptersUrl = null,
    )

    @Test
    fun `new episodes are stored and a digest is posted`() = runTest {
        podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        val fetcher = FakeFetcher().apply {
            set("https://example.com/feed", FetchResult(200, "<rss/>", "\"v1\"", null))
        }
        val parser = FakeParser().apply {
            feed = ParsedPodcast(
                "Example",
                "Author",
                null,
                null,
                "https://example.com",
                listOf(episode("g1", "One", 1_000), episode("g2", "Two", 2_000)),
            )
        }
        val notifier = RecordingNotifier()

        val summary = runner(fetcher, parser, notifier).refreshAll()

        assertEquals(2, summary.newEpisodes)
        assertEquals(0, summary.failedPodcasts)
        assertEquals(2, episodes.observeShowEpisodes(
            podcasts.observePodcasts().first().single().id,
            EpisodeFilter.ALL,
        ).first().size)
        assertEquals(listOf(2 to 1), notifier.digests)
        val podcast = podcasts.observePodcasts().first().single()
        assertEquals("\"v1\"", podcast.etag)
        assertEquals("success", podcast.lastResult)
        assertEquals("Author", podcast.author)
    }

    @Test
    fun `digest skips shows with notifications off`() = runTest {
        val id = podcasts.addPodcast("Quiet", "https://example.com/feed", null, null, null, null)
        podcasts.setNotifyNewEpisodes(id, false)
        val fetcher = FakeFetcher().apply {
            set("https://example.com/feed", FetchResult(200, "<rss/>", null, null))
        }
        val parser = FakeParser().apply {
            feed = ParsedPodcast("Quiet", null, null, null, null, listOf(episode("g1", "One", 1_000)))
        }
        val notifier = RecordingNotifier()

        runner(fetcher, parser, notifier).refreshAll()

        assertTrue(notifier.digests.isEmpty())
    }

    @Test
    fun `304 posts nothing and keeps the feed`() = runTest {
        podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        val fetcher = FakeFetcher().apply {
            set("https://example.com/feed", FetchResult(304, null, "\"v1\"", null))
        }
        val notifier = RecordingNotifier()

        val summary = runner(fetcher, FakeParser(), notifier).refreshAll()

        assertEquals(0, summary.newEpisodes)
        assertEquals(0, summary.failedPodcasts)
        assertTrue(notifier.digests.isEmpty())
        assertEquals("notModified", podcasts.observePodcasts().first().single().lastResult)
    }

    @Test
    fun `a failing podcast does not stop the refresh`() = runTest {
        podcasts.addPodcast("Broken", "https://broken.example/feed", null, null, null, null)
        podcasts.addPodcast("Good", "https://good.example/feed", null, null, null, null)
        val fetcher = FakeFetcher().apply {
            set("https://good.example/feed", FetchResult(200, "<rss/>", null, null))
        }
        val parser = FakeParser().apply {
            feed = ParsedPodcast("Good", null, null, null, null, listOf(episode("g1", "One", 1_000)))
        }

        val summary = runner(fetcher, parser, RecordingNotifier()).refreshAll()

        assertEquals(1, summary.newEpisodes)
        assertEquals(1, summary.failedPodcasts)
        assertEquals("error", podcasts.observePodcasts().first().first { it.title == "Broken" }.lastResult)
    }

    @Test
    fun `refresh failures and parse exceptions are recorded with show context`() = runTest {
        podcasts.addPodcast("Broken HTTP", "https://broken.example/feed", null, null, null, null)
        podcasts.addPodcast("Broken Parse", "https://parse.example/feed", null, null, null, null)
        val fetcher = FakeFetcher().apply {
            set("https://broken.example/feed", FetchResult(503, null, null, null))
            set("https://parse.example/feed", FetchResult(200, "<rss/>", null, null))
        }
        val parser = object : FeedParser {
            override suspend fun parse(xml: String): ParsedPodcast =
                throw IOException("malformed xml")
        }
        val log = RecordingLog()

        val summary = runner(fetcher, parser, RecordingNotifier(), log = log).refreshAll()

        assertEquals(2, summary.failedPodcasts)
        val text = log.read()
        assertTrue("HTTP failure missing from:\n$text", text.contains("Broken HTTP"))
        assertTrue(text.contains("https://broken.example/feed"))
        assertTrue(text.contains("HTTP 503"))
        assertTrue("parse failure missing from:\n$text", text.contains("Broken Parse"))
        assertTrue(text.contains("https://parse.example/feed"))
        assertTrue(text.contains("malformed xml"))
        assertTrue("stack trace missing from:\n$text", text.contains("IOException"))
    }

    @Test
    fun `re-fetching updates instead of duplicating and preserves played state`() = runTest {
        podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        val fetcher = FakeFetcher().apply {
            set("https://example.com/feed", FetchResult(200, "<rss/>", null, null))
        }
        val parser = FakeParser().apply {
            feed = ParsedPodcast("Example", null, null, null, null, listOf(episode("g1", "One", 1_000)))
        }
        val runner = runner(fetcher, parser, RecordingNotifier())

        runner.refreshAll()
        val podcastId = podcasts.observePodcasts().first().single().id
        val episodeId = episodes.observeShowEpisodes(podcastId, EpisodeFilter.ALL).first().single().episode.id
        episodes.setPlayed(episodeId, true)
        episodes.savePlaybackPosition(episodeId, 90_000)
        episodes.setSpeedOverride(episodeId, 1.5f)

        val summary = runner.refreshAll()

        assertEquals(0, summary.newEpisodes)
        assertEquals(1, episodes.observeShowEpisodes(podcastId, EpisodeFilter.ALL).first().size)
        val stored = episodes.getEpisode(episodeId)!!
        assertTrue(stored.played)
        assertEquals(90_000, stored.playbackPositionMs)
        assertEquals(1.5f, stored.speedOverride)
    }

    @Test
    fun `refresh purges podcasts soft-deleted more than seven days ago`() = runTest {
        val id = podcasts.addPodcast("Old", "https://old.example/feed", null, null, null, null)
        podcasts.deletePodcast(id)
        database.podcastDao().softDeletePodcast(id, clock.millis() - 8L * 24 * 60 * 60 * 1000)

        runner(FakeFetcher(), FakeParser(), RecordingNotifier()).refreshAll()

        assertNotNull(podcasts.observePodcasts().first())
        assertEquals(0, podcasts.observePodcasts().first().size)
        assertEquals(null, podcasts.getPodcast(id))
    }

    @Test
    fun `wifi only skips refresh all on a metered network`() = runTest {
        podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        settings.setWifiOnly(true)
        val fetcher = FakeFetcher().apply {
            set("https://example.com/feed", FetchResult(200, "<rss/>", null, null))
        }
        val parser = FakeParser().apply {
            feed = ParsedPodcast("Example", null, null, null, null, listOf(episode("g1", "One", 1_000)))
        }

        val summary = runner(fetcher, parser, RecordingNotifier(), FakeNetwork(unmetered = false)).refreshAll()

        assertTrue(summary.skippedMetered)
        assertEquals("Wi-Fi only — refresh skipped", summary.displayText())
        assertEquals(0, summary.newEpisodes)
        assertEquals(0, fetcher.calls)
        assertEquals(0, episodes.observeShowEpisodes(
            podcasts.observePodcasts().first().single().id,
            EpisodeFilter.ALL,
        ).first().size)
    }

    @Test
    fun `refreshing a soft-deleted show is skipped`() = runTest {
        val id = podcasts.addPodcast("Gone", "https://gone.example/feed", null, null, null, null)
        podcasts.deletePodcast(id)
        val fetcher = FakeFetcher().apply {
            set("https://gone.example/feed", FetchResult(200, "<rss/>", null, null))
        }

        val summary = runner(fetcher, FakeParser(), RecordingNotifier()).refreshFeed(id)

        assertEquals(0, summary.newEpisodes)
        assertEquals(0, summary.failedPodcasts)
        assertEquals(0, fetcher.calls)
    }

    @Test
    fun `wifi only skips a single feed refresh on a metered network`() = runTest {
        val id = podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        settings.setWifiOnly(true)
        val fetcher = FakeFetcher().apply {
            set("https://example.com/feed", FetchResult(200, "<rss/>", null, null))
        }

        val summary = runner(fetcher, FakeParser(), RecordingNotifier(), FakeNetwork(unmetered = false))
            .refreshFeed(id)

        assertTrue(summary.skippedMetered)
        assertEquals(0, fetcher.calls)
    }

    @Test
    fun `wifi only allows the refresh on an unmetered network`() = runTest {
        podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        settings.setWifiOnly(true)
        val fetcher = FakeFetcher().apply {
            set("https://example.com/feed", FetchResult(200, "<rss/>", null, null))
        }
        val parser = FakeParser().apply {
            feed = ParsedPodcast("Example", null, null, null, null, listOf(episode("g1", "One", 1_000)))
        }

        val summary = runner(fetcher, parser, RecordingNotifier(), FakeNetwork(unmetered = true)).refreshAll()

        assertFalse(summary.skippedMetered)
        assertEquals("1 new · 0 failed", summary.displayText())
        assertEquals(1, summary.newEpisodes)
        assertEquals(1, fetcher.calls)
    }

    @Test
    fun `wifi only off refreshes on a metered network`() = runTest {
        podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        val fetcher = FakeFetcher().apply {
            set("https://example.com/feed", FetchResult(200, "<rss/>", null, null))
        }
        val parser = FakeParser().apply {
            feed = ParsedPodcast("Example", null, null, null, null, listOf(episode("g1", "One", 1_000)))
        }

        val summary = runner(fetcher, parser, RecordingNotifier(), FakeNetwork(unmetered = false)).refreshAll()

        assertFalse(summary.skippedMetered)
        assertEquals(1, summary.newEpisodes)
        assertEquals(1, fetcher.calls)
    }
}
