package com.crowleysimon.podcasts.testing

import android.content.Context
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.settings.createSettingsDataStore
import java.util.UUID
import kotlinx.coroutines.CoroutineScope

/** A [SettingsStore] on a uniquely named file, isolated from every other test. */
fun testSettingsStore(context: Context, scope: CoroutineScope): SettingsStore =
    SettingsStore(createSettingsDataStore(context, scope, "settings-test-${UUID.randomUUID()}"))
