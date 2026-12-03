package com.crowleysimon.podcasts.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ChapterRepositoryTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var chapters: ChapterRepository

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        chapters = ChapterRepository(database.podcastDao(), clock)
    }

    @After
    fun tearDown() {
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
    fun `replace stores chapters ordered and idempotently`() = runTest {
        seedEpisode("e1", "https://example.com/chapters.json")
        chapters.replace(
            "e1",
            listOf(
                ParsedChapter(10_000, "Second", null),
                ParsedChapter(0, "First", "https://example.com/1.png"),
            ),
            source = "PODCASTING_2_0",
        )

        val stored = chapters.observeChapters("e1").first()
        assertEquals(listOf(0L, 10_000L), stored.map { it.startMs })
        assertEquals("PODCASTING_2_0", stored.first().source)
        assertEquals("https://example.com/1.png", stored.first().imageUrl)

        chapters.replace("e1", listOf(ParsedChapter(0, "Only", null)), source = "PODCASTING_2_0")
        assertEquals(1, chapters.observeChapters("e1").first().size)
    }

    @Test
    fun `pending ids cover missing and stale chapters`() = runTest {
        seedEpisode("missing", "https://example.com/a.json")
        seedEpisode("fresh", "https://example.com/b.json")
        seedEpisode("stale", "https://example.com/c.json")
        seedEpisode("noUrl", null)
        chapters.replace("fresh", listOf(ParsedChapter(0, "Fresh", null)), source = "PODCASTING_2_0")
        chapters.replace("stale", listOf(ParsedChapter(0, "Stale", null)), source = "PODCASTING_2_0")
        database.podcastDao().replaceChapters(
            "stale",
            listOf(
                ChapterEntity(
                    id = "stale:0",
                    episodeId = "stale",
                    startMs = 0,
                    title = "Stale",
                    imageUrl = null,
                    source = "PODCASTING_2_0",
                    fetchedAt = 0,
                ),
            ),
            fetchedAt = clock.millis(),
        )

        val pending = chapters.pendingEpisodeIds(
            staleBefore = clock.millis() - 30L * 24 * 60 * 60 * 1000,
            limit = 10,
        )
        assertEquals(setOf("missing", "stale"), pending.toSet())
    }
}
