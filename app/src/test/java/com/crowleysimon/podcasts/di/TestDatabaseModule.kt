package com.crowleysimon.podcasts.di

import android.content.Context
import androidx.room.Room
import com.crowleysimon.podcasts.data.ListeningSessionDao
import com.crowleysimon.podcasts.data.PodcastDao
import com.crowleysimon.podcasts.data.PodcastsDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import javax.inject.Singleton

@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [DatabaseModule::class])
object TestDatabaseModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): PodcastsDatabase =
        Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .build()

    @Provides
    fun provideDao(database: PodcastsDatabase): PodcastDao = database.podcastDao()

    @Provides
    fun provideListeningSessionDao(database: PodcastsDatabase): ListeningSessionDao =
        database.listeningSessionDao()
}
