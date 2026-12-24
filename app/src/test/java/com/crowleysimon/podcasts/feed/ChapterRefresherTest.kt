package com.crowleysimon.podcasts.feed

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.ChapterRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.EpisodeRepository
import com.crowleysimon.podcasts.data.ParsedChapter
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.testing.RecordingLog
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChapterRefresherTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var episodes: EpisodeRepository
    private lateinit var chapters: ChapterRepository
    private lateinit var server: MockWebServer

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class FakeClient : ChaptersClient {
        val requested = mutableListOf<String>()
        var result: List<ParsedChapter> = listOf(ParsedChapter(0, "One", null))

        override suspend fun fetch(url: String): List<ParsedChapter> {
            requested += url
            return result
        }
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        episodes = EpisodeRepository(database.podcastDao(), clock)
        chapters = ChapterRepository(database.podcastDao(), clock)
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
        database.close()
    }

    private suspend fun seedEpisode(id: String, chaptersUrl: String?) {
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
                    chaptersUrl = chaptersUrl,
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
    fun `fetches missing chapters and caches them`() = runTest {
        seedEpisode("e1", "https://example.com/1.json")
        val client = FakeClient()
        val refresher = ChapterRefresher(episodes, chapters, client, clock)

        val fetched = refresher.refreshPending()

        assertEquals(1, fetched)
        assertEquals(listOf("https://example.com/1.json"), client.requested)
        assertEquals(1, chapters.observeChapters("e1").first().size)
        assertEquals("PODCASTING_2_0", chapters.observeChapters("e1").first().single().source)
    }

    @Test
    fun `skips fresh chapters and episodes without a url`() = runTest {
        seedEpisode("fresh", "https://example.com/fresh.json")
        seedEpisode("noUrl", null)
        chapters.replace("fresh", listOf(ParsedChapter(0, "One", null)), "PODCASTING_2_0")
        val client = FakeClient()
        val refresher = ChapterRefresher(episodes, chapters, client, clock)

        assertEquals(0, refresher.refreshPending())
        assertEquals(emptyList<String>(), client.requested)
    }

    @Test
    fun `an empty chapters response is marked fetched and not retried`() = runTest {
        seedEpisode("e1", "https://example.com/1.json")
        val client = FakeClient().apply { result = emptyList() }
        val refresher = ChapterRefresher(episodes, chapters, client, clock)

        refresher.refreshPending()

        assertEquals(listOf("https://example.com/1.json"), client.requested)
        assertEquals(0, chapters.observeChapters("e1").first().size)
        assertEquals(emptyList<String>(), chapters.pendingEpisodeIds(clock.millis() - THIRTY_DAYS_MS, 10))
    }

    @Test
    fun `an empty response is retried once the marker goes stale`() = runTest {
        seedEpisode("e1", "https://example.com/1.json")
        ChapterRepository(
            database.podcastDao(),
            Clock.fixed(Instant.parse("2026-08-01T10:00:00Z"), ZoneId.of("UTC")),
        ).replace("e1", emptyList(), "PODCASTING_2_0")
        val client = FakeClient()
        val refresher = ChapterRefresher(episodes, chapters, client, clock)

        refresher.refreshPending()

        assertEquals(listOf("https://example.com/1.json"), client.requested)
    }

    @Test
    fun `a failing fetch is silent and bounded to ten per refresh`() = runTest {
        repeat(12) { index -> seedEpisode("e$index", "https://example.com/$index.json") }
        val client = object : ChaptersClient {
            val requested = mutableListOf<String>()

            override suspend fun fetch(url: String): List<ParsedChapter> {
                requested += url
                error("boom")
            }
        }
        val refresher = ChapterRefresher(episodes, chapters, client, clock)

        assertEquals(0, refresher.refreshPending())
        assertEquals(10, client.requested.size)
        assertEquals(0, chapters.observeChapters("e0").first().size)
    }

    @Test
    fun `a failing chapters fetch is logged with episode and url`() = runTest {
        seedEpisode("e1", "https://example.com/1.json")
        val log = RecordingLog()
        val client = object : ChaptersClient {
            override suspend fun fetch(url: String): List<ParsedChapter> = error("boom")
        }

        ChapterRefresher(episodes, chapters, client, clock, log).refreshPending()

        val text = log.read()
        assertTrue("episode missing from:\n$text", text.contains("e1"))
        assertTrue("url missing from:\n$text", text.contains("https://example.com/1.json"))
        assertTrue("cause missing from:\n$text", text.contains("boom"))
    }

    @Test
    fun `a malformed body is skipped and the episode stays pending`() = runTest {
        seedEpisode("e1", server.url("/chapters.json").toString())
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"chapters": [{"startTime": """),
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"chapters": [{"startTime": 0, "title": "One"}]}""",
            ),
        )
        val refresher = ChapterRefresher(episodes, chapters, HttpChaptersClient(OkHttpClient()), clock)

        assertEquals(0, refresher.refreshPending())

        assertEquals(0, chapters.observeChapters("e1").first().size)
        assertEquals(
            listOf("e1"),
            chapters.pendingEpisodeIds(clock.millis() - THIRTY_DAYS_MS, 10),
        )

        assertEquals(1, refresher.refreshPending())
        assertEquals(listOf("One"), chapters.observeChapters("e1").first().map { it.title })
        assertEquals(
            emptyList<String>(),
            chapters.pendingEpisodeIds(clock.millis() - THIRTY_DAYS_MS, 10),
        )
    }

    private companion object {
        const val THIRTY_DAYS_MS = 30L * 24 * 60 * 60 * 1000
    }
}
