package com.crowleysimon.podcasts.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope

/**
 * The [name] exists so tests can give each test its own file; production always uses
 * the default. Only one DataStore may be active for a given file at a time.
 */
internal fun createSettingsDataStore(
    context: Context,
    scope: CoroutineScope,
    name: String = "settings",
): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
        scope = scope,
        produceFile = { context.preferencesDataStoreFile(name) },
        corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
    )
