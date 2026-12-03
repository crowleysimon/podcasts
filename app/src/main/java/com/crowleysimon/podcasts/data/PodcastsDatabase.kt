package com.crowleysimon.podcasts.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        PodcastEntity::class,
        EpisodeEntity::class,
        QueueItemEntity::class,
        ChapterEntity::class,
        ListeningSessionEntity::class,
    ],
    version = 5,
    exportSchema = false,
)
abstract class PodcastsDatabase : RoomDatabase() {
    abstract fun podcastDao(): PodcastDao

    abstract fun listeningSessionDao(): ListeningSessionDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE episodes ADD COLUMN chaptersFetchedAt INTEGER")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE episodes ADD COLUMN downloadAttempts INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE podcasts ADD COLUMN skipFirstMs INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE podcasts ADD COLUMN skipLastMs INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `listening_sessions` (
                        `id` TEXT NOT NULL,
                        `episodeId` TEXT NOT NULL,
                        `podcastId` TEXT NOT NULL,
                        `podcastTitle` TEXT,
                        `startedAt` INTEGER NOT NULL,
                        `endedAt` INTEGER NOT NULL,
                        `wallMs` INTEGER NOT NULL,
                        `contentMs` INTEGER NOT NULL,
                        `silenceMs` INTEGER NOT NULL,
                        `speed` REAL NOT NULL,
                        `seekForwardMs` INTEGER NOT NULL,
                        `seekBackMs` INTEGER NOT NULL,
                        `introSkippedMs` INTEGER NOT NULL,
                        `outroSkippedMs` INTEGER NOT NULL,
                        `completed` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_listening_sessions_startedAt` " +
                        "ON `listening_sessions` (`startedAt`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_listening_sessions_podcastId` " +
                        "ON `listening_sessions` (`podcastId`)",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_listening_sessions_episodeId` " +
                        "ON `listening_sessions` (`episodeId`)",
                )
            }
        }
    }
}
