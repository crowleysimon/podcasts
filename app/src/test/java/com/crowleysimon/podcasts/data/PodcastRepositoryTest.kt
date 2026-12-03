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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PodcastRepositoryTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var repository: PodcastRepository

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        repository = PodcastRepository(database.podcastDao(), clock)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun addPodcast(url: String = "https://example.com/feed"): String =
        repository.addPodcast(
            title = "Example",
            feedUrl = url,
            siteUrl = null,
            descriptionHtml = null,
            author = null,
            imageUrl = null,
        )

    private fun episode(id: String, podcastId: String): EpisodeEntity =
        EpisodeEntity(
            id = id,
            podcastId = podcastId,
            guid = id,
            title = "Episode",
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
            playedAt = null,
            lastPlayedAt = null,
            speedOverride = null,
            downloadPath = null,
            downloadTotalBytes = null,
            downloadError = null,
            firstSeenAt = 1_000,
            updatedAt = 1_000,
        )

    @Test
    fun `upserting a podcast preserves its episodes`() = runTest {
        val id = addPodcast()
        val dao = database.podcastDao()
        dao.upsertEpisodes(listOf(episode("e1", id)))

        dao.upsertPodcast(dao.getPodcast(id)!!.copy(title = "Renamed"))

        assertEquals("Renamed", dao.getPodcast(id)!!.title)
        assertEquals(listOf("e1"), dao.episodesForPodcast(id).map { it.id })
    }

    @Test
    fun `re-subscribing a previously unsubscribed feed restores the show`() = runTest {
        val first = addPodcast("https://example.com/feed/")
        val dao = database.podcastDao()
        dao.upsertEpisodes(listOf(episode("e1", first)))
        repository.deletePodcast(first)

        val second = repository.addPodcast(
            title = "Rebranded",
            feedUrl = "HTTPS://Example.com/feed#fragment",
            siteUrl = null,
            descriptionHtml = null,
            author = null,
            imageUrl = null,
        )

        assertEquals(first, second)
        val restored = repository.observePodcast(second).first()
        assertNotNull(restored)
        assertEquals("Rebranded", restored!!.title)
        assertNull(restored.deletedAt)
        assertEquals(listOf("e1"), dao.episodesForPodcast(second).map { it.id })
    }

    @Test
    fun `adding the same normalised url returns the existing id`() = runTest {
        val first = addPodcast("https://example.com/feed")
        val second = addPodcast("HTTPS://Example.com/feed/#x")
        assertEquals(first, second)
        assertEquals(1, repository.observePodcasts().first().size)
    }

    @Test
    fun `unsubscribe soft-deletes and purge removes`() = runTest {
        val id = addPodcast()
        repository.deletePodcast(id)
        assertNull(repository.observePodcast(id).first())

        repository.purgeDeleted(clock.millis() + 8L * 24 * 60 * 60 * 1000)
        assertNull(repository.getPodcast(id))
    }

    @Test
    fun `show toggles persist`() = runTest {
        val id = addPodcast()
        repository.setAutoDownload(id, true)
        repository.setAutoDownloadCount(id, 5)
        repository.setNotifyNewEpisodes(id, false)

        val podcast = repository.getPodcast(id)!!
        assertTrue(podcast.autoDownload)
        assertEquals(5, podcast.autoDownloadCount)
        assertEquals(false, podcast.notifyNewEpisodes)
    }

    @Test
    fun `search matches show titles`() = runTest {
        addPodcast("https://example.com/a")
        addPodcast("https://other.example/b")
        repository.addPodcast("Tech Talk", "https://tech.example/feed", null, null, null, null)

        assertEquals(1, repository.searchPodcasts("talk").first().size)
    }

    @Test
    fun `search treats LIKE wildcards literally`() = runTest {
        repository.addPodcast("100% Real", "https://example.com/a", null, null, null, null)
        repository.addPodcast("1000 Days", "https://example.com/b", null, null, null, null)
        repository.addPodcast("under_score", "https://example.com/c", null, null, null, null)
        repository.addPodcast("underXscore", "https://example.com/d", null, null, null, null)
        repository.addPodcast("path\\file", "https://example.com/e", null, null, null, null)

        assertEquals(listOf("100% Real"), repository.searchPodcasts("100%").first().map { it.title })
        assertEquals(listOf("under_score"), repository.searchPodcasts("under_").first().map { it.title })
        assertEquals(listOf("path\\file"), repository.searchPodcasts("path\\").first().map { it.title })
    }

    @Test
    fun `per-show skip values persist`() = runTest {
        val id = addPodcast()
        repository.setSkipFirstMs(id, 30_000)
        repository.setSkipLastMs(id, 45_000)

        val podcast = repository.getPodcast(id)!!
        assertEquals(30_000L, podcast.skipFirstMs)
        assertEquals(45_000L, podcast.skipLastMs)
    }
}
