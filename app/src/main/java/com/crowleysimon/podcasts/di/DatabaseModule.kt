package com.crowleysimon.podcasts.di

import android.content.Context
import androidx.room.Room
import com.crowleysimon.podcasts.data.ListeningSessionDao
import com.crowleysimon.podcasts.data.PodcastDao
import com.crowleysimon.podcasts.data.PodcastsDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): PodcastsDatabase =
        Room.databaseBuilder(context, PodcastsDatabase::class.java, "podcasts.db")
            .addMigrations(
                PodcastsDatabase.MIGRATION_1_2,
                PodcastsDatabase.MIGRATION_2_3,
                PodcastsDatabase.MIGRATION_3_4,
                PodcastsDatabase.MIGRATION_4_5,
            )
            .build()

    @Provides
    fun provideDao(database: PodcastsDatabase): PodcastDao = database.podcastDao()

    @Provides
    fun provideListeningSessionDao(database: PodcastsDatabase): ListeningSessionDao =
        database.listeningSessionDao()
}
