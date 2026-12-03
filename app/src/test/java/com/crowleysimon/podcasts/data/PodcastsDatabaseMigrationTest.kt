package com.crowleysimon.podcasts.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PodcastsDatabaseMigrationTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(DB_NAME)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(DB_NAME)
    }

    @Test
    fun migrationFrom1To2AddsChaptersFetchedAtAndPreservesRows() {
        createVersion1()

        val database = Room.databaseBuilder(context, PodcastsDatabase::class.java, DB_NAME)
            .addMigrations(
                PodcastsDatabase.MIGRATION_1_2,
                PodcastsDatabase.MIGRATION_2_3,
                PodcastsDatabase.MIGRATION_3_4,
                PodcastsDatabase.MIGRATION_4_5,
            )
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                val dao = database.podcastDao()
                val episode = dao.getEpisode("e1")!!
                assertEquals("Episode", episode.title)
                assertEquals("https://example.com/chapters.json", episode.chaptersUrl)
                assertNull(episode.chaptersFetchedAt)
                assertEquals("Show", dao.getPodcast("p1")!!.title)

                dao.setChaptersFetchedAt("e1", 42L)

                assertEquals(42L, dao.getEpisode("e1")!!.chaptersFetchedAt)
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun migrationFrom2To3AddsDownloadAttemptsAndPreservesRows() {
        createVersion2()

        val database = Room.databaseBuilder(context, PodcastsDatabase::class.java, DB_NAME)
            .addMigrations(
                PodcastsDatabase.MIGRATION_2_3,
                PodcastsDatabase.MIGRATION_3_4,
                PodcastsDatabase.MIGRATION_4_5,
            )
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                val dao = database.podcastDao()
                val episode = dao.getEpisode("e1")!!
                assertEquals("Episode", episode.title)
                assertEquals("https://example.com/chapters.json", episode.chaptersUrl)
                assertEquals(0, episode.downloadAttempts)
                assertEquals("Show", dao.getPodcast("p1")!!.title)

                assertEquals(1, dao.recordDownloadAttempt("e1", 42L))
                assertEquals(1, dao.getEpisode("e1")!!.downloadAttempts)

                dao.resetDownloadAttempts("e1", 43L)
                assertEquals(0, dao.getEpisode("e1")!!.downloadAttempts)
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun migrationFrom3To4AddsSkipFieldsAndPreservesRows() {
        createVersion3()

        val database = Room.databaseBuilder(context, PodcastsDatabase::class.java, DB_NAME)
            .addMigrations(PodcastsDatabase.MIGRATION_3_4, PodcastsDatabase.MIGRATION_4_5)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                val dao = database.podcastDao()
                val podcast = dao.getPodcast("p1")!!
                assertEquals("Show", podcast.title)
                assertEquals(0L, podcast.skipFirstMs)
                assertEquals(0L, podcast.skipLastMs)

                dao.setSkipFirstMs("p1", 30_000, 42L)
                dao.setSkipLastMs("p1", 45_000, 43L)

                assertEquals(30_000L, dao.getPodcast("p1")!!.skipFirstMs)
                assertEquals(45_000L, dao.getPodcast("p1")!!.skipLastMs)
            }
        } finally {
            database.close()
        }
    }

    @Test
    fun migrationFrom4To5CreatesListeningSessionsAndPreservesRows() {
        createVersion4()

        val database = Room.databaseBuilder(context, PodcastsDatabase::class.java, DB_NAME)
            .addMigrations(PodcastsDatabase.MIGRATION_4_5)
            .allowMainThreadQueries()
            .build()
        try {
            runBlocking {
                assertEquals("Show", database.podcastDao().getPodcast("p1")!!.title)

                val dao = database.listeningSessionDao()
                dao.insert(
                    ListeningSessionEntity(
                        id = "s1", episodeId = "e1", podcastId = "p1", podcastTitle = "Show",
                        startedAt = 1000, endedAt = 2000, wallMs = 1000, contentMs = 1000,
                        silenceMs = 0, speed = 1f, seekForwardMs = 0, seekBackMs = 0,
                        introSkippedMs = 0, outroSkippedMs = 0, completed = false,
                    ),
                )
                assertEquals(1, dao.sessions().size)
            }
        } finally {
            database.close()
        }
    }

    private fun createVersion1() = createDatabase(version = 1, schema = VERSION_1_SCHEMA)

    private fun createVersion2() = createDatabase(version = 2, schema = VERSION_2_SCHEMA)

    private fun createVersion3() = createDatabase(version = 3, schema = VERSION_3_SCHEMA)

    private fun createVersion4() = createDatabase(version = 4, schema = VERSION_4_SCHEMA)

    private fun createDatabase(version: Int, schema: List<String>) {
        val configuration = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(DB_NAME)
            .callback(
                object : SupportSQLiteOpenHelper.Callback(version) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        schema.forEach(db::execSQL)
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                },
            )
            .build()
        val helper = FrameworkSQLiteOpenHelperFactory().create(configuration)
        val db = helper.writableDatabase
        try {
            db.execSQL(
                """
                INSERT INTO podcasts (id, title, author, descriptionHtml, imageUrl, feedUrl, siteUrl,
                    lastFetchedAt, lastResult, etag, lastModified, errorMessage, autoDownload,
                    autoDownloadCount, notifyNewEpisodes, createdAt, updatedAt, deletedAt)
                VALUES ('p1', 'Show', NULL, NULL, NULL, 'https://example.com/feed', NULL,
                    NULL, NULL, NULL, NULL, NULL, 0, 3, 1, 1000, 1000, NULL)
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO episodes (id, podcastId, guid, title, descriptionHtml, link, audioUrl,
                    audioLengthBytes, audioMimeType, durationSeconds, publishedAt, imageUrl,
                    seasonNumber, episodeNumber, chaptersUrl, played, playedAt, playbackPositionMs,
                    lastPlayedAt, speedOverride, downloadState, downloadPath, downloadedBytes,
                    downloadTotalBytes, downloadError, firstSeenAt, updatedAt)
                VALUES ('e1', 'p1', 'g1', 'Episode', NULL, NULL, 'https://example.com/e1.mp3',
                    NULL, NULL, 600, 1000, NULL, NULL, NULL, 'https://example.com/chapters.json',
                    0, NULL, 0, NULL, NULL, 'NONE', NULL, 0, NULL, NULL, 1000, 1000)
                """.trimIndent(),
            )
        } finally {
            db.close()
        }
    }

    private companion object {
        const val DB_NAME = "podcasts-migration-test.db"

        val VERSION_1_SCHEMA = listOf(
            "CREATE TABLE IF NOT EXISTS `podcasts` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, " +
                "`author` TEXT, `descriptionHtml` TEXT, `imageUrl` TEXT, `feedUrl` TEXT NOT NULL, " +
                "`siteUrl` TEXT, `lastFetchedAt` INTEGER, `lastResult` TEXT, `etag` TEXT, " +
                "`lastModified` TEXT, `errorMessage` TEXT, `autoDownload` INTEGER NOT NULL, " +
                "`autoDownloadCount` INTEGER NOT NULL, `notifyNewEpisodes` INTEGER NOT NULL, " +
                "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, `deletedAt` INTEGER, " +
                "PRIMARY KEY(`id`))",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_podcasts_feedUrl` ON `podcasts` (`feedUrl`)",
            "CREATE INDEX IF NOT EXISTS `index_podcasts_deletedAt` ON `podcasts` (`deletedAt`)",
            "CREATE TABLE IF NOT EXISTS `episodes` (`id` TEXT NOT NULL, `podcastId` TEXT NOT NULL, " +
                "`guid` TEXT, `title` TEXT NOT NULL, `descriptionHtml` TEXT, `link` TEXT, " +
                "`audioUrl` TEXT NOT NULL, `audioLengthBytes` INTEGER, `audioMimeType` TEXT, " +
                "`durationSeconds` INTEGER, `publishedAt` INTEGER, `imageUrl` TEXT, " +
                "`seasonNumber` INTEGER, `episodeNumber` INTEGER, `chaptersUrl` TEXT, " +
                "`played` INTEGER NOT NULL, `playedAt` INTEGER, `playbackPositionMs` INTEGER NOT NULL, " +
                "`lastPlayedAt` INTEGER, `speedOverride` REAL, `downloadState` TEXT NOT NULL, " +
                "`downloadPath` TEXT, `downloadedBytes` INTEGER NOT NULL, `downloadTotalBytes` INTEGER, " +
                "`downloadError` TEXT, `firstSeenAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                "PRIMARY KEY(`id`), FOREIGN KEY(`podcastId`) REFERENCES `podcasts`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_episodes_podcastId` ON `episodes` (`podcastId`)",
            "CREATE INDEX IF NOT EXISTS `index_episodes_guid` ON `episodes` (`guid`)",
            "CREATE INDEX IF NOT EXISTS `index_episodes_publishedAt` ON `episodes` (`publishedAt`)",
            "CREATE INDEX IF NOT EXISTS `index_episodes_firstSeenAt` ON `episodes` (`firstSeenAt`)",
            "CREATE INDEX IF NOT EXISTS `index_episodes_played` ON `episodes` (`played`)",
            "CREATE INDEX IF NOT EXISTS `index_episodes_lastPlayedAt` ON `episodes` (`lastPlayedAt`)",
            "CREATE INDEX IF NOT EXISTS `index_episodes_downloadState` ON `episodes` (`downloadState`)",
            "CREATE INDEX IF NOT EXISTS `index_episodes_podcastId_publishedAt` " +
                "ON `episodes` (`podcastId`, `publishedAt`)",
            "CREATE TABLE IF NOT EXISTS `queue_items` (`id` TEXT NOT NULL, `episodeId` TEXT NOT NULL, " +
                "`position` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`episodeId`) REFERENCES `episodes`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_queue_items_episodeId` " +
                "ON `queue_items` (`episodeId`)",
            "CREATE INDEX IF NOT EXISTS `index_queue_items_position` ON `queue_items` (`position`)",
            "CREATE TABLE IF NOT EXISTS `chapters` (`id` TEXT NOT NULL, `episodeId` TEXT NOT NULL, " +
                "`startMs` INTEGER NOT NULL, `title` TEXT NOT NULL, `imageUrl` TEXT, " +
                "`source` TEXT NOT NULL, `fetchedAt` INTEGER NOT NULL, PRIMARY KEY(`id`), " +
                "FOREIGN KEY(`episodeId`) REFERENCES `episodes`(`id`) " +
                "ON UPDATE NO ACTION ON DELETE CASCADE )",
            "CREATE INDEX IF NOT EXISTS `index_chapters_episodeId` ON `chapters` (`episodeId`)",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_chapters_episodeId_startMs` " +
                "ON `chapters` (`episodeId`, `startMs`)",
        )

        val VERSION_2_SCHEMA = VERSION_1_SCHEMA.map { sql ->
            if (sql.startsWith("CREATE TABLE IF NOT EXISTS `episodes`")) {
                sql.replace("`chaptersUrl` TEXT,", "`chaptersUrl` TEXT, `chaptersFetchedAt` INTEGER,")
            } else {
                sql
            }
        }

        val VERSION_3_SCHEMA = VERSION_2_SCHEMA.map { sql ->
            if (sql.startsWith("CREATE TABLE IF NOT EXISTS `episodes`")) {
                sql.replace(
                    "`chaptersFetchedAt` INTEGER,",
                    "`chaptersFetchedAt` INTEGER, `downloadAttempts` INTEGER NOT NULL DEFAULT 0,",
                )
            } else {
                sql
            }
        }

        val VERSION_4_SCHEMA = VERSION_3_SCHEMA.map { sql ->
            if (sql.startsWith("CREATE TABLE IF NOT EXISTS `podcasts`")) {
                sql.replace(
                    "`deletedAt` INTEGER, ",
                    "`deletedAt` INTEGER, `skipFirstMs` INTEGER NOT NULL DEFAULT 0, " +
                        "`skipLastMs` INTEGER NOT NULL DEFAULT 0, ",
                )
            } else {
                sql
            }
        }
    }
}
