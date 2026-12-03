package com.crowleysimon.podcasts.di

import android.annotation.SuppressLint
import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.PlaybackLooperProvider
import com.crowleysimon.podcasts.playback.PodcastRenderersFactory
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object PlaybackModule {
    @Provides
    @Singleton
    fun provideRenderersFactory(@ApplicationContext context: Context): PodcastRenderersFactory =
        PodcastRenderersFactory(context)

    // PlaybackLooperProvider is restricted to the Media3 library group; it is exposed
    // deliberately so tests can give ExoPlayer a test-owned looper (TestPlaybackLooper).
    @SuppressLint("RestrictedApi")
    @OptIn(UnstableApi::class)
    @Provides
    @Singleton
    fun providePlaybackLooperProvider(): PlaybackLooperProvider = PlaybackLooperProvider()
}
