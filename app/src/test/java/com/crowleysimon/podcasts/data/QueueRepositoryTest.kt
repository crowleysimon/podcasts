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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class QueueRepositoryTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var queue: QueueRepository

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        queue = QueueRepository(database.podcastDao(), clock)
        runTest {
            val podcasts = PodcastRepository(database.podcastDao(), clock)
            val episodes = EpisodeRepository(database.podcastDao(), clock)
            val podcastId =
                podcasts.addPodcast("Example", "https://example.com/feed", null, null, null, "https://example.com/art.png")
            listOf("e1", "e2", "e3").forEach { id ->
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
        }
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun ids(): List<String> = queue.queueEntries().map { it.episodeId }

    @Test
    fun `enqueue appends once and rewrites positions`() = runTest {
        queue.enqueue("e1")
        queue.enqueue("e2")
        queue.enqueue("e1")

        assertEquals(listOf("e1", "e2"), ids())
        assertEquals(listOf(0, 1), queue.queueEntries().map { it.position })
        assertTrue(queue.isQueued("e2"))
        assertFalse(queue.isQueued("e3"))
    }

    @Test
    fun `play next inserts after the current index`() = runTest {
        queue.enqueue("e1")
        queue.enqueue("e3")
        queue.playNext("e2", currentIndex = 0)

        assertEquals(listOf("e1", "e2", "e3"), ids())
    }

    @Test
    fun `play now and move to top put the episode first`() = runTest {
        queue.enqueue("e1")
        queue.enqueue("e2")
        queue.playNow("e3")
        assertEquals(listOf("e3", "e1", "e2"), ids())

        queue.moveToTop("e2")
        assertEquals(listOf("e2", "e3", "e1"), ids())
    }

    @Test
    fun `move up and down swap neighbours`() = runTest {
        queue.enqueue("e1")
        queue.enqueue("e2")
        queue.enqueue("e3")
        queue.moveDown("e1")
        assertEquals(listOf("e2", "e1", "e3"), ids())
        queue.moveUp("e3")
        assertEquals(listOf("e2", "e3", "e1"), ids())
    }

    @Test
    fun `remove and clear work`() = runTest {
        queue.enqueue("e1")
        queue.enqueue("e2")
        queue.remove("e1")
        assertEquals(listOf("e2"), ids())
        queue.clear()
        assertEquals(emptyList<String>(), ids())
    }

    @Test
    fun `queued episode without artwork falls back to podcast artwork`() = runTest {
        queue.enqueue("e1")

        assertEquals("https://example.com/art.png", queue.queueEntries().single().imageUrl)
        assertEquals("https://example.com/art.png", queue.observeQueueEntries().first().single().imageUrl)
    }

    @Test
    fun `queued episode keeps its own artwork`() = runTest {
        val episode = database.podcastDao().getEpisode("e1")!!
        database.podcastDao().upsertEpisodes(listOf(episode.copy(imageUrl = "https://example.com/e1.png")))
        queue.enqueue("e1")

        assertEquals("https://example.com/e1.png", queue.queueEntries().single().imageUrl)
        assertEquals("https://example.com/e1.png", queue.observeQueueEntries().first().single().imageUrl)
    }
}
