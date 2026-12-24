package com.crowleysimon.podcasts.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.feed.ParsedEpisode
import com.crowleysimon.podcasts.feed.ParsedPodcast
import java.time.Clock
import java.time.Instant
import java.lang.reflect.Proxy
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
class EpisodeRepositoryTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun seedEpisode(
        podcastId: String,
        id: String,
        title: String,
        publishedAt: Long?,
        positionMs: Long = 0,
        played: Boolean = false,
        durationSeconds: Long? = null,
        lastPlayedAt: Long? = null,
    ) {
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = id,
                    podcastId = podcastId,
                    guid = id,
                    title = title,
                    descriptionHtml = null,
                    link = null,
                    audioUrl = "https://example.com/$id.mp3",
                    audioLengthBytes = null,
                    audioMimeType = null,
                    durationSeconds = durationSeconds,
                    publishedAt = publishedAt,
                    imageUrl = null,
                    seasonNumber = null,
                    episodeNumber = null,
                    chaptersUrl = null,
                    played = played,
                    playedAt = null,
                    playbackPositionMs = positionMs,
                    lastPlayedAt = lastPlayedAt,
                    speedOverride = null,
                    downloadState = DownloadState.NONE.name,
                    downloadPath = null,
                    downloadedBytes = 0,
                    downloadTotalBytes = null,
                    downloadError = null,
                    firstSeenAt = publishedAt ?: 0,
                    updatedAt = 0,
                ),
            ),
        )
    }

    @Test
    fun `latest episodes are ordered and limited`() = runTest {
        val podcastId = podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        seedEpisode(podcastId, "e1", "One", 1_000)
        seedEpisode(podcastId, "e2", "Two", 2_000)
        seedEpisode(podcastId, "e3", "Three", 3_000)

        val latest = episodes.observeLatestEpisodes(2).first()
        assertEquals(listOf("e3", "e2"), latest.map { it.episode.id })
    }

    @Test
    fun `latest episodes exclude played episodes`() = runTest {
        val podcastId = podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        seedEpisode(podcastId, "unplayed", "Unplayed", 1_000)
        seedEpisode(podcastId, "played", "Played", 2_000, played = true)

        val latest = episodes.observeLatestEpisodes(10).first()
        assertEquals(listOf("unplayed"), latest.map { it.episode.id })
    }

    @Test
    fun `new releases cap each show at ten while keeping more than ten overall`() = runTest {
        val showA = podcasts.addPodcast("Show A", "https://a.example/feed", null, null, null, null)
        val showB = podcasts.addPodcast("Show B", "https://b.example/feed", null, null, null, null)
        for (i in 1..12) {
            seedEpisode(showA, "a$i", "A $i", i.toLong())
        }
        for (i in 1..5) {
            seedEpisode(showB, "b$i", "B $i", 19L + i)
        }

        val releases = episodes.observeNewReleases().first()

        assertEquals(
            listOf(
                "b5", "b4", "b3", "b2", "b1",
                "a12", "a11", "a10", "a9", "a8", "a7", "a6", "a5", "a4", "a3",
            ),
            releases.map { it.episode.id },
        )
    }

    @Test
    fun `new releases respect the overall limit`() = runTest {
        val showA = podcasts.addPodcast("Show A", "https://a.example/feed", null, null, null, null)
        val showB = podcasts.addPodcast("Show B", "https://b.example/feed", null, null, null, null)
        seedEpisode(showA, "a1", "A 1", 1_000)
        seedEpisode(showA, "a2", "A 2", 2_000)
        seedEpisode(showB, "b1", "B 1", 3_000)
        seedEpisode(showB, "b2", "B 2", 4_000)

        val releases = episodes.observeNewReleases(limit = 3, perPodcastLimit = 10).first()

        assertEquals(listOf("b2", "b1", "a2"), releases.map { it.episode.id })
    }

    @Test
    fun `new releases exclude played episodes and deleted shows`() = runTest {
        val active = podcasts.addPodcast("Active", "https://active.example/feed", null, null, null, null)
        val deleted = podcasts.addPodcast("Deleted", "https://deleted.example/feed", null, null, null, null)
        seedEpisode(active, "unplayed", "Unplayed", 1_000)
        seedEpisode(active, "played", "Played", 2_000, played = true)
        seedEpisode(deleted, "deleted-show", "Deleted show episode", 3_000)
        podcasts.deletePodcast(deleted)

        val releases = episodes.observeNewReleases().first()

        assertEquals(listOf("unplayed"), releases.map { it.episode.id })
    }

    @Test
    fun `continue listening requires progress away from both ends`() = runTest {
        val podcastId = podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        seedEpisode(podcastId, "started", "Started", 1_000, positionMs = 120_000, durationSeconds = 1_800, lastPlayedAt = 5_000)
        seedEpisode(podcastId, "tiny", "Tiny", 1_000, positionMs = 5_000, durationSeconds = 1_800, lastPlayedAt = 4_000)
        seedEpisode(podcastId, "nearEnd", "Near end", 1_000, positionMs = 1_790_000, durationSeconds = 1_800, lastPlayedAt = 3_000)
        seedEpisode(podcastId, "played", "Played", 1_000, positionMs = 60_000, played = true, lastPlayedAt = 2_000)

        val listening = episodes.observeContinueListening(3).first()
        assertEquals(listOf("started"), listening.map { it.episode.id })
    }

    @Test
    fun `show filters split played and downloaded`() = runTest {
        val podcastId = podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        seedEpisode(podcastId, "unplayed", "Unplayed", 1_000)
        seedEpisode(podcastId, "played", "Played", 2_000, played = true)
        database.podcastDao().setDownloadState("unplayed", DownloadState.DOWNLOADED.name, null, 1)

        assertEquals(2, episodes.observeShowEpisodes(podcastId, EpisodeFilter.ALL).first().size)
        assertEquals(1, episodes.observeShowEpisodes(podcastId, EpisodeFilter.UNPLAYED).first().size)
        assertEquals(1, episodes.observeShowEpisodes(podcastId, EpisodeFilter.DOWNLOADED).first().size)
    }

    @Test
    fun `upserting an episode preserves its queue items and chapters`() = runTest {
        val podcastId = podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        seedEpisode(podcastId, "e1", "One", 1_000)
        val dao = database.podcastDao()
        dao.insertQueueItems(listOf(QueueItemEntity(id = "q1", episodeId = "e1", position = 0, addedAt = 1)))
        dao.insertChapters(
            listOf(
                ChapterEntity(
                    id = "c1",
                    episodeId = "e1",
                    startMs = 0,
                    title = "Intro",
                    imageUrl = null,
                    source = "JSON",
                    fetchedAt = 1,
                ),
            ),
        )

        seedEpisode(podcastId, "e1", "One updated", 1_000)

        assertEquals(1, dao.queueCountForEpisode("e1"))
        assertEquals(listOf("c1"), dao.chaptersForEpisode("e1").map { it.id })
    }

    @Test
    fun `changing the chapters url clears cached chapters`() = runTest {
        val podcastId = podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        val podcast = podcasts.getPodcast(podcastId)!!
        val oldFeed = ParsedPodcast(
            title = "Example",
            author = null,
            descriptionHtml = null,
            imageUrl = null,
            siteUrl = null,
            episodes = listOf(parsedEpisode("https://example.com/old.json")),
        )
        episodes.applyRefreshResult(podcast, oldFeed, fetchedAt = 1_000, etag = null, lastModified = null)
        val episodeId = database.podcastDao().episodesForPodcast(podcastId).single().id
        database.podcastDao().insertChapters(
            listOf(
                ChapterEntity(
                    id = "c1",
                    episodeId = episodeId,
                    startMs = 0,
                    title = "Intro",
                    imageUrl = null,
                    source = "PODCASTING_2_0",
                    fetchedAt = 1,
                ),
            ),
        )

        episodes.applyRefreshResult(
            podcast,
            oldFeed.copy(episodes = listOf(parsedEpisode("https://example.com/new.json"))),
            fetchedAt = 2_000,
            etag = null,
            lastModified = null,
        )

        assertEquals("https://example.com/new.json", episodes.getEpisode(episodeId)!!.chaptersUrl)
        assertEquals(0, database.podcastDao().chaptersForEpisode(episodeId).size)
    }

    @Test
    fun `refresh transaction rolls back chapter and episode writes when podcast write fails`() = runTest {
        val podcastId = podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        val podcast = podcasts.getPodcast(podcastId)!!
        val oldFeed = ParsedPodcast(
            title = "Example",
            author = null,
            descriptionHtml = null,
            imageUrl = null,
            siteUrl = null,
            episodes = listOf(parsedEpisode("https://example.com/old.json")),
        )
        episodes.applyRefreshResult(podcast, oldFeed, 1_000, null, null)
        val episodeId = database.podcastDao().episodesForPodcast(podcastId).single().id
        database.podcastDao().insertChapters(
            listOf(ChapterEntity("c1", episodeId, 0, "Intro", null, "JSON", 1)),
        )
        // The unique feed URL constraint is not checked until the podcast write, after
        // the changed-chapter deletion and new episode/chapter writes in the transaction.
        val duplicateFeedUrl = "https://example.com/${podcastId}.xml"
        database.openHelper.writableDatabase.execSQL(
            "INSERT INTO podcasts (id, title, feedUrl, autoDownload, autoDownloadCount, notifyNewEpisodes, " +
                "skipFirstMs, skipLastMs, createdAt, updatedAt) VALUES (?, ?, ?, 0, 3, 1, 0, 0, 1, 1)",
            arrayOf("conflicting-show", "Conflicting show", duplicateFeedUrl),
        )
        val failure = runCatching {
            episodes.applyRefreshResult(
                podcast.copy(feedUrl = duplicateFeedUrl),
                oldFeed.copy(
                    title = "Updated title",
                    episodes = listOf(parsedEpisode("https://example.com/new.json")),
                ),
                2_000,
                "new-etag",
                null,
            )
        }.exceptionOrNull()

        assertTrue(failure.toString(), failure is android.database.sqlite.SQLiteException)
        assertEquals("https://example.com/old.json", episodes.getEpisode(episodeId)!!.chaptersUrl)
        assertTrue(
            database.podcastDao().episodesForPodcast(podcastId)
                .none { it.chaptersUrl == "https://example.com/new.json" },
        )
        assertEquals(listOf("c1"), database.podcastDao().chaptersForEpisode(episodeId).map { it.id })
        assertEquals("Example", podcasts.getPodcast(podcastId)!!.title)
        assertNull(podcasts.getPodcast(podcastId)!!.etag)
    }

    @Test
    fun `changing the chapters url invalidates the fetched marker`() = runTest {
        val podcastId = podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        val podcast = podcasts.getPodcast(podcastId)!!
        val oldFeed = ParsedPodcast(
            title = "Example",
            author = null,
            descriptionHtml = null,
            imageUrl = null,
            siteUrl = null,
            episodes = listOf(parsedEpisode("https://example.com/old.json")),
        )
        episodes.applyRefreshResult(podcast, oldFeed, fetchedAt = 1_000, etag = null, lastModified = null)
        val episodeId = database.podcastDao().episodesForPodcast(podcastId).single().id
        ChapterRepository(database.podcastDao(), clock)
            .replace(episodeId, listOf(ParsedChapter(0, "Intro", null)), "PODCASTING_2_0")

        episodes.applyRefreshResult(
            podcast,
            oldFeed.copy(episodes = listOf(parsedEpisode("https://example.com/new.json"))),
            fetchedAt = 2_000,
            etag = null,
            lastModified = null,
        )

        val pending = ChapterRepository(database.podcastDao(), clock).pendingEpisodeIds(
            staleBefore = clock.millis() - 30L * 24 * 60 * 60 * 1000,
            limit = 10,
        )
        assertTrue(episodeId in pending)
    }

    private fun parsedEpisode(chaptersUrl: String?) = ParsedEpisode(
        guid = "e1",
        title = "One",
        descriptionHtml = null,
        link = null,
        audioUrl = "https://example.com/e1.mp3",
        audioLengthBytes = null,
        audioMimeType = null,
        durationSeconds = null,
        publishedAt = 1_000,
        imageUrl = null,
        seasonNumber = null,
        episodeNumber = null,
        chaptersUrl = chaptersUrl,
    )

    @Test
    fun `show episodes exclude soft-deleted podcasts`() = runTest {
        val podcastId = podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        seedEpisode(podcastId, "e1", "One", 1_000)

        assertEquals(1, episodes.observeShowEpisodes(podcastId, EpisodeFilter.ALL).first().size)

        podcasts.deletePodcast(podcastId)

        assertEquals(0, episodes.observeShowEpisodes(podcastId, EpisodeFilter.ALL).first().size)
    }

    @Test
    fun `downloads exclude soft-deleted podcasts`() = runTest {
        val podcastId = podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        seedEpisode(podcastId, "e1", "One", 1_000)
        database.podcastDao().setDownloadState("e1", DownloadState.DOWNLOADED.name, null, 1)

        assertEquals(1, database.podcastDao().observeDownloadsByState(DownloadState.DOWNLOADED.name).first().size)

        podcasts.deletePodcast(podcastId)

        assertEquals(0, database.podcastDao().observeDownloadsByState(DownloadState.DOWNLOADED.name).first().size)
    }

    @Test
    fun `search treats LIKE wildcards literally`() = runTest {
        val podcastId = podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        seedEpisode(podcastId, "percent", "100% Real", 1_000)
        seedEpisode(podcastId, "digits", "1000 Days", 2_000)
        seedEpisode(podcastId, "underscore", "under_score", 3_000)
        seedEpisode(podcastId, "wildcard", "underXscore", 4_000)
        seedEpisode(podcastId, "slash", "path\\file", 5_000)

        assertEquals(listOf("percent"), episodes.searchEpisodes("100%").first().map { it.episode.id })
        assertEquals(listOf("underscore"), episodes.searchEpisodes("under_").first().map { it.episode.id })
        assertEquals(listOf("slash"), episodes.searchEpisodes("path\\").first().map { it.episode.id })
    }

    @Test
    fun `played and speed overrides persist`() = runTest {
        val podcastId = podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, null)
        seedEpisode(podcastId, "e1", "One", 1_000)

        episodes.setPlayed("e1", true)
        episodes.setSpeedOverride("e1", 1.5f)
        episodes.savePlaybackPosition("e1", 42_000, lastPlayedAt = 7_000)

        val episode = episodes.getEpisode("e1")!!
        assertTrue(episode.played)
        assertEquals(1.5f, episode.speedOverride)
        assertEquals(42_000L, episode.playbackPositionMs)
        assertEquals(7_000L, episode.lastPlayedAt)
        assertNull(episodes.getEpisode("missing"))
    }

    @Test
    fun `mark all played only touches the show`() = runTest {
        val first = podcasts.addPodcast("A", "https://a.example/feed", null, null, null, null)
        val second = podcasts.addPodcast("B", "https://b.example/feed", null, null, null, null)
        seedEpisode(first, "a1", "A one", 1_000)
        seedEpisode(second, "b1", "B one", 1_000)

        episodes.markAllPlayed(first)

        assertTrue(episodes.getEpisode("a1")!!.played)
        assertFalse(episodes.getEpisode("b1")!!.played)
    }
}
