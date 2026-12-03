package com.crowleysimon.podcasts.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import dagger.Module
import dagger.Provides
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.hilt.testing.TestInstallIn
import java.io.File
import java.util.UUID
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope

/**
 * Replaces the production store with a real DataStore on a uniquely named file, so no
 * preference state can leak between tests (Robolectric shares the app data directory
 * across test classes within a run).
 */
@Module
@TestInstallIn(components = [SingletonComponent::class], replaces = [SettingsModule::class])
object TestSettingsModule {
    /**
     * A test can install a store whose first emission it controls, before Hilt
     * builds the activity's graph. Tests that need the normal disk-backed store
     * leave this null.
     */
    @Volatile
    var dataStoreOverride: DataStore<Preferences>? = null

    @Provides
    @Singleton
    fun provideSettingsDataStore(
        @ApplicationContext context: Context,
        scope: CoroutineScope,
    ): DataStore<Preferences> =
        dataStoreOverride ?: PreferenceDataStoreFactory.create(
            scope = scope,
            produceFile = {
                File(context.cacheDir, "settings-test-${UUID.randomUUID()}.preferences_pb")
            },
            corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
        )
}
