package com.crowleysimon.podcasts.playback.library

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
import com.crowleysimon.podcasts.R
import com.crowleysimon.podcasts.data.QueueRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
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
class PodcastLibraryTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var library: PodcastLibrary
    private lateinit var podcasts: PodcastRepository
    private lateinit var episodes: EpisodeRepository
    private val clock = Clock.fixed(Instant.parse("2026-09-14T10:00:00Z"), ZoneId.of("UTC"))
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val ctx = context
        database = Room.inMemoryDatabaseBuilder(ctx, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        episodes = EpisodeRepository(database.podcastDao(), clock)
        library = PodcastLibrary(
            podcasts = podcasts,
            episodes = episodes,
            downloads = DownloadRepository(database.podcastDao(), clock, context),
            queue = QueueRepository(database.podcastDao(), clock),
            context = context,
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun seedPodcast(
        id: String,
        title: String,
        deletedAt: Long? = null,
    ): String {
        database.podcastDao().upsertPodcast(
            PodcastEntity(
                id = id,
                title = title,
                author = null,
                descriptionHtml = null,
                imageUrl = "https://example.com/$id.jpg",
                feedUrl = "https://example.com/$id/feed",
                siteUrl = null,
                lastFetchedAt = null,
                lastResult = null,
                etag = null,
                lastModified = null,
                errorMessage = null,
                autoDownload = false,
                autoDownloadCount = 3,
                notifyNewEpisodes = true,
                createdAt = clock.millis(),
                updatedAt = clock.millis(),
                deletedAt = deletedAt,
            ),
        )
        return id
    }

    private suspend fun seedEpisode(
        id: String,
        podcastId: String,
        title: String,
        publishedAt: Long,
        downloadState: DownloadState = DownloadState.NONE,
        downloadPath: String? = null,
    ) {
        database.podcastDao().upsertEpisodes(
            listOf(
                EpisodeEntity(
                    id = id,
                    podcastId = podcastId,
                    guid = null,
                    title = title,
                    descriptionHtml = null,
                    link = null,
                    audioUrl = "https://example.com/$id.mp3",
                    audioLengthBytes = null,
                    audioMimeType = null,
                    durationSeconds = 120,
                    publishedAt = publishedAt,
                    imageUrl = null,
                    seasonNumber = null,
                    episodeNumber = null,
                    chaptersUrl = null,
                    playedAt = null,
                    lastPlayedAt = null,
                    speedOverride = null,
                    downloadState = downloadState.name,
                    downloadPath = downloadPath,
                    downloadTotalBytes = null,
                    downloadError = null,
                    firstSeenAt = publishedAt,
                    updatedAt = publishedAt,
                ),
            ),
        )
    }

    @Test
    fun rootExposesFourBrowsableTabs() = runTest {
        val root = library.root()

        assertEquals(
            listOf(
                PodcastLibrary.QUEUE_ID,
                PodcastLibrary.SHOWS_ID,
                PodcastLibrary.RECENT_ID,
                PodcastLibrary.DOWNLOADS_ID,
            ),
            root.map { it.id },
        )
        assertTrue(root.all { it.isBrowsable && !it.isPlayable })
    }

    @Test
    fun rootTitlesUseStringResources() = runTest {
        val root = library.root()

        assertEquals(context.getString(R.string.title_queue), root[0].title)
        assertEquals(context.getString(R.string.title_subscriptions), root[1].title)
        assertEquals(context.getString(R.string.title_recent), root[2].title)
        assertEquals(context.getString(R.string.title_downloads), root[3].title)
        assertEquals(context.getString(R.string.app_name), library.item(PodcastLibrary.ROOT_ID)?.title)
    }

    @Test
    fun podcastLibraryTitlesUseStringResources() {
        val sourceFile = java.io.File(System.getProperty("user.dir")).walkTopDown()
            .firstOrNull { it.name == "PodcastLibrary.kt" && it.path.contains("playback/library") }
            ?: error("PodcastLibrary.kt not found; cwd=${System.getProperty("user.dir")}")
        val source = sourceFile.readText()
        assertTrue(source.contains("R.string.title_queue"))
        assertFalse(source.contains("title = \"Queue\""))
    }

    @Test
    fun rootChildrenReturnsTheFourTabs() = runTest {
        val children = library.children(PodcastLibrary.ROOT_ID, page = 0, pageSize = 50)

        assertEquals(
            listOf(
                PodcastLibrary.QUEUE_ID,
                PodcastLibrary.SHOWS_ID,
                PodcastLibrary.RECENT_ID,
                PodcastLibrary.DOWNLOADS_ID,
            ),
            children.map { it.id },
        )
        assertTrue(children.all { it.isBrowsable && !it.isPlayable })
    }

    @Test
    fun showsAreAlphabeticalAndOpenToTheirEpisodes() = runTest {
        seedPodcast("p1", "Zebra Show")
        seedPodcast("p2", "Apple Show")
        seedPodcast("p3", "Deleted Show", deletedAt = 1L)
        seedEpisode("e1", "p2", "Newest", publishedAt = 300L)
        seedEpisode("e2", "p2", "Older", publishedAt = 100L)

        val shows = library.children(PodcastLibrary.SHOWS_ID, page = 0, pageSize = 50)

        assertEquals(listOf("podcast:p2", "podcast:p1"), shows.map { it.id })
        val p2Episodes = library.children("podcast:p2", page = 0, pageSize = 50)
        assertEquals(listOf("episode:e1", "episode:e2"), p2Episodes.map { it.id })
        assertEquals("Apple Show", p2Episodes.first().subtitle)
        assertTrue(p2Episodes.all { it.isPlayable && !it.isBrowsable })
    }

    @Test
    fun recentIsCappedAtFiftyNewestAcrossShows() = runTest {
        seedPodcast("p1", "Show")
        repeat(60) { index ->
            seedEpisode("e$index", "p1", "Episode $index", publishedAt = index.toLong())
        }

        val recent = library.children(PodcastLibrary.RECENT_ID, page = 0, pageSize = 50)

        assertEquals(50, recent.size)
        assertEquals("episode:e59", recent.first().id)
    }

    @Test
    fun pagingReturnsStableSlices() = runTest {
        seedPodcast("p1", "Show")
        repeat(120) { index ->
            seedEpisode("e$index", "p1", "Episode $index", publishedAt = index.toLong())
        }

        val page0 = library.children("podcast:p1", page = 0, pageSize = 50)
        val page1 = library.children("podcast:p1", page = 1, pageSize = 50)

        assertEquals(50, page0.size)
        assertEquals(50, page1.size)
        assertEquals("episode:e119", page0.first().id)
        assertEquals("episode:e69", page1.first().id)
    }

    @Test
    fun pagingHandlesPartialAndEmptyPages() = runTest {
        seedPodcast("p1", "Show")
        repeat(5) { index ->
            seedEpisode("e$index", "p1", "Episode $index", publishedAt = index.toLong())
        }

        val page0 = library.children("podcast:p1", page = 0, pageSize = 2)
        val page1 = library.children("podcast:p1", page = 1, pageSize = 2)
        val page2 = library.children("podcast:p1", page = 2, pageSize = 2)
        val page3 = library.children("podcast:p1", page = 3, pageSize = 2)
        val boundary = library.children("podcast:p1", page = 1, pageSize = 5)
        val coerced = library.children("podcast:p1", page = -1, pageSize = 0)

        assertEquals(listOf("episode:e4", "episode:e3"), page0.map { it.id })
        assertEquals(listOf("episode:e2", "episode:e1"), page1.map { it.id })
        assertEquals(listOf("episode:e0"), page2.map { it.id })
        assertTrue(page3.isEmpty())
        assertTrue(boundary.isEmpty())
        assertEquals(listOf("episode:e4"), coerced.map { it.id })
    }

    @Test
    fun pagingClampsExtremePageIndexes() = runTest {
        seedPodcast("p1", "Show")
        seedEpisode("e1", "p1", "Episode", publishedAt = 1L)

        val entries = library.children("podcast:p1", page = Int.MAX_VALUE, pageSize = 50)

        assertTrue(entries.isEmpty())
    }

    @Test
    fun downloadsExposeTheLocalPath() = runTest {
        seedPodcast("p1", "Show")
        seedEpisode(
            "e1",
            "p1",
            "Downloaded",
            publishedAt = 1L,
            downloadState = DownloadState.DOWNLOADED,
            downloadPath = "/data/user/0/app/files/e1.mp3",
        )
        seedEpisode("e2", "p1", "Streaming", publishedAt = 2L)

        val downloads = library.children(PodcastLibrary.DOWNLOADS_ID, page = 0, pageSize = 50)

        assertEquals(listOf("episode:e1"), downloads.map { it.id })
        assertEquals("/data/user/0/app/files/e1.mp3", downloads.first().downloadPath)
    }

    @Test
    fun undownloadedEpisodesHideTheirDownloadPath() = runTest {
        seedPodcast("p1", "Show")
        seedEpisode(
            "e1",
            "p1",
            "Streaming",
            publishedAt = 1L,
            downloadState = DownloadState.NONE,
            downloadPath = "/data/user/0/app/files/e1.mp3",
        )

        val entries = library.children("podcast:p1", page = 0, pageSize = 50)

        assertNull(entries.single().downloadPath)
    }

    @Test
    fun undownloadedQueueEntriesHideTheirDownloadPath() = runTest {
        seedPodcast("p1", "Show")
        seedEpisode(
            "e1",
            "p1",
            "Streaming",
            publishedAt = 1L,
            downloadState = DownloadState.NONE,
            downloadPath = "/data/user/0/app/files/e1.mp3",
        )
        val queue = QueueRepository(database.podcastDao(), clock)
        queue.playNow("e1")

        val entries = library.children(PodcastLibrary.QUEUE_ID, page = 0, pageSize = 50)

        assertNull(entries.single().downloadPath)
    }

    @Test
    fun queueReturnsTheRoomOrderIncludingTheCurrentItem() = runTest {
        seedPodcast("p1", "Show")
        seedEpisode("e1", "p1", "First", publishedAt = 1L)
        seedEpisode("e2", "p1", "Second", publishedAt = 2L)
        val queue = QueueRepository(database.podcastDao(), clock)
        queue.playNow("e1")
        queue.enqueue("e2")

        val entries = library.children(PodcastLibrary.QUEUE_ID, page = 0, pageSize = 50)

        assertEquals(listOf("episode:e1", "episode:e2"), entries.map { it.id })
    }

    @Test
    fun searchMatchesEpisodesAndShowsLocally() = runTest {
        seedPodcast("p1", "Astronomy Weekly")
        seedPodcast("p2", "Cooking Show")
        seedEpisode("e1", "p1", "The Astronomy of Mars", publishedAt = 1L)
        seedEpisode("e2", "p2", "Sourdough", publishedAt = 2L)

        val results = library.search("astronomy")

        assertEquals(listOf("episode:e1", "podcast:p1"), results.map { it.id })
    }

    @Test
    fun searchIgnoresBlankQueries() = runTest {
        seedPodcast("p1", "Astronomy Weekly")
        seedEpisode("e1", "p1", "The Astronomy of Mars", publishedAt = 1L)

        assertTrue(library.search("").isEmpty())
        assertTrue(library.search("   ").isEmpty())
    }

    @Test
    fun searchCapsEpisodeAndShowMatches() = runTest {
        repeat(25) { index -> seedPodcast("p$index", "Common Show $index") }
        repeat(25) { index ->
            seedEpisode("e$index", "p0", "Common Episode $index", publishedAt = index.toLong())
        }

        val results = library.search("common")

        assertEquals(30, results.size)
        assertEquals(20, results.count { it.id.startsWith("episode:") })
        assertEquals(10, results.count { it.id.startsWith("podcast:") })
    }

    @Test
    fun itemResolvesRootPodcastAndEpisodeIds() = runTest {
        seedPodcast("p1", "Show")
        seedEpisode("e1", "p1", "Episode", publishedAt = 1L)

        assertEquals(PodcastLibrary.ROOT_ID, library.item(PodcastLibrary.ROOT_ID)?.id)
        assertEquals("podcast:p1", library.item("podcast:p1")?.id)
        assertEquals("episode:e1", library.item("episode:e1")?.id)
        assertNull(library.item("episode:missing"))
        assertNull(library.item("unknown:1"))
    }

    @Test
    fun itemHidesDeletedPodcasts() = runTest {
        seedPodcast("p1", "Deleted Show", deletedAt = 1L)

        assertNull(library.item("podcast:p1"))
    }

    @Test
    fun itemHidesEpisodesOfDeletedShows() = runTest {
        seedPodcast("p1", "Deleted Show", deletedAt = 1L)
        seedEpisode("e1", "p1", "Episode", publishedAt = 1L)

        assertNull(library.item("episode:e1"))
    }

    @Test
    fun episodeIdRoundTripsFromItemId() {
        assertEquals("abc", PodcastLibrary.episodeIdFromItemId("episode:abc"))
        assertNull(PodcastLibrary.episodeIdFromItemId("podcast:abc"))
        assertNull(PodcastLibrary.episodeIdFromItemId("root/queue"))
    }
}
