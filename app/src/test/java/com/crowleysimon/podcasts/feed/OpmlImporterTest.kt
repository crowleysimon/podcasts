package com.crowleysimon.podcasts.feed

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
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
class OpmlImporterTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var repository: PodcastRepository
    private lateinit var importer: OpmlImporter

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private val opml = """
        <?xml version="1.0"?>
        <opml version="2.0">
          <body>
            <outline text="Tech">
              <outline type="rss" text="Example" xmlUrl="https://example.com/feed"/>
            </outline>
            <outline type="rss" text="Insecure" xmlUrl="http://insecure.example/feed"/>
            <outline type="rss" text="Example duplicate" xmlUrl="HTTPS://Example.com/feed/"/>
          </body>
        </opml>
    """.trimIndent()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        repository = PodcastRepository(database.podcastDao(), clock)
        importer = OpmlImporter(repository)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `import adds, dedupes and counts failures`() = runTest {
        val summary = importer.import(opml)

        assertEquals(
            ImportSummary(
                added = 1,
                duplicates = 1,
                failed = 1,
                failedFeeds = listOf(OpmlFeed("Insecure", "http://insecure.example/feed", null)),
            ),
            summary,
        )
        assertEquals(1, repository.observePodcasts().first().size)
        assertEquals("Example", repository.observePodcasts().first().single().title)
    }

    @Test
    fun `importing twice skips everything the second time`() = runTest {
        importer.import(opml)
        val second = importer.import(opml)

        assertEquals(
            ImportSummary(
                added = 0,
                duplicates = 2,
                failed = 1,
                failedFeeds = listOf(OpmlFeed("Insecure", "http://insecure.example/feed", null)),
            ),
            second,
        )
        assertEquals(1, repository.observePodcasts().first().size)
    }

    @Test
    fun `duplicate insecure entries are recorded once`() = runTest {
        val duplicates = """
            <?xml version="1.0"?>
            <opml version="2.0">
              <body>
                <outline type="rss" text="Insecure" xmlUrl="http://insecure.example/feed"/>
                <outline type="rss" text="Insecure again" xmlUrl="HTTP://INSECURE.example/feed/"/>
              </body>
            </opml>
        """.trimIndent()

        val summary = importer.import(duplicates)

        assertEquals(1, summary.failed)
        assertEquals(1, summary.duplicates)
        assertEquals(
            listOf(OpmlFeed("Insecure", "http://insecure.example/feed", null)),
            summary.failedFeeds,
        )
    }

    @Test
    fun `retrying a failed feed upgrades it to https and subscribes`() = runTest {
        val failed = importer.import(opml).failedFeeds.single()

        val result = importer.retry(failed)

        assertEquals(true, result)
        assertEquals(
            "https://insecure.example/feed",
            repository.observePodcasts().first().single { it.title == "Insecure" }.feedUrl,
        )
    }

    @Test
    fun `retrying a feed that cannot be upgraded fails`() = runTest {
        val result = importer.retry(OpmlFeed("Broken", "ftp://example.com/feed", null))

        assertEquals(false, result)
        assertEquals(0, repository.observePodcasts().first().size)
    }

    @Test
    fun `retrying an already-subscribed feed reports success without duplicating`() = runTest {
        importer.import(opml)
        val failed = importer.import(opml).failedFeeds.single()

        assertEquals(true, importer.retry(failed))
        assertEquals(2, repository.observePodcasts().first().size)
    }

    @Test
    fun `export round-trips the subscriptions`() = runTest {
        importer.import(opml)
        val exporter = OpmlExporter(repository)

        val xml = exporter.export()
        assertEquals(true, xml.contains("https://example.com/feed"))
        assertEquals(1, OpmlCodec.parse(xml).size)
    }
}
