package com.crowleysimon.podcasts.settings

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.crowleysimon.family.ui.prefs.FamilyPreferencesClient
import com.crowleysimon.family.ui.prefs.FamilyPreferencesContract
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.notifications.NotificationPermission
import com.crowleysimon.podcasts.ui.screens.settings.SettingsViewModel
import com.crowleysimon.podcasts.work.RefreshScheduler
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class FamilyPreferencesIntegrationTest {
    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class NoOpScheduler : RefreshScheduler {
        override fun schedulePeriodic() = Unit
        override fun refreshNow() = Unit
    }

    private class GrantedPermission : NotificationPermission {
        override fun isGranted(): Boolean = true
    }

    private fun newStore(context: Context, scope: CoroutineScope): SettingsStore =
        SettingsStore(
            dataStore = createSettingsDataStore(context, scope, "family-prefs-${UUID.randomUUID()}"),
            familyPreferences = FamilyPreferencesClient.observe(context)
                .shareIn(scope, SharingStarted.Eagerly, replay = 1),
        )

    @Test
    fun `falls back to system theme and default hint bar when Settings provider is absent`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val store = newStore(context, scope)
            assertEquals(ThemeMode.SYSTEM, store.themeMode.first())
            assertEquals(HintBarStyle.DEFAULT, store.hintBarStyle.first())
            assertNull(store.themeModeOverride.first())
            assertNull(store.hintBarStyleOverride.first())
            assertFalse(store.isFamilyPreferencesAvailable.first())
            assertFalse(store.hasAppearanceOverride.first())

            store.setThemeMode(ThemeMode.LIGHT)
            store.setHintBarStyle(HintBarStyle.COMPACT)
            assertEquals(ThemeMode.LIGHT, store.themeMode.first())
            assertEquals(HintBarStyle.COMPACT, store.hintBarStyle.first())
            assertTrue(store.hasAppearanceOverride.first())
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `reflects family provider live updates and gives local overrides precedence until cleared`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        Robolectric.buildContentProvider(FakeFamilyPrefsProvider::class.java)
            .create(FamilyPreferencesContract.AUTHORITY)
        FakeFamilyPrefsProvider.theme = "DARK"
        FakeFamilyPrefsProvider.hint = "COMPACT"

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        val clock = Clock.fixed(Instant.parse("2026-09-15T10:00:00Z"), ZoneId.of("UTC"))
        val store = newStore(context, scope)
        val viewModel = SettingsViewModel(
            settings = store,
            downloads = DownloadRepository(database.podcastDao(), clock, context),
            imageLoader = ImageLoader.Builder(context).build(),
            scheduler = NoOpScheduler(),
            permission = GrantedPermission(),
            diagnostics = com.crowleysimon.podcasts.testing.testDiagnosticsExporter(
                context,
                database,
                store,
                clock,
                scope,
            ),
            clock = clock,
        )
        try {
            // Follows family provider when no local override is saved.
            assertTrue(store.isFamilyPreferencesAvailable.first())
            assertEquals(ThemeMode.DARK, store.themeMode.first())
            assertEquals(HintBarStyle.COMPACT, store.hintBarStyle.first())
            assertFalse(store.hasAppearanceOverride.first())
            assertFalse(viewModel.canFollowFamily.value)

            // Live provider updates propagate automatically while following family.
            FakeFamilyPrefsProvider.theme = "LIGHT"
            FakeFamilyPrefsProvider.hint = "OFF"
            context.contentResolver.notifyChange(FamilyPreferencesContract.CONTENT_URI, null)
            shadowOf(Looper.getMainLooper()).idle()
            withContext(Dispatchers.IO) {
                try {
                    withTimeout(20_000) {
                        assertEquals(ThemeMode.LIGHT, store.themeMode.first { it == ThemeMode.LIGHT })
                        assertEquals(HintBarStyle.OFF, store.hintBarStyle.first { it == HintBarStyle.OFF })
                    }
                } catch (e: TimeoutCancellationException) {
                    throw AssertionError(
                        "Timed out at [live-update]: read=${FamilyPreferencesClient.read(context)}, " +
                            "theme=${store.themeMode.first()}, hint=${store.hintBarStyle.first()}, " +
                            "avail=${store.isFamilyPreferencesAvailable.first()}",
                        e,
                    )
                }
            }

            // Local overrides take precedence over family values.
            store.setThemeMode(ThemeMode.DARK)
            store.setHintBarStyle(HintBarStyle.DEFAULT)
            assertEquals(ThemeMode.DARK, store.themeMode.first())
            assertEquals(HintBarStyle.DEFAULT, store.hintBarStyle.first())
            assertEquals(ThemeMode.DARK, store.themeModeOverride.first())
            assertEquals(HintBarStyle.DEFAULT, store.hintBarStyleOverride.first())
            assertTrue(store.hasAppearanceOverride.first())
            withContext(Dispatchers.IO) {
                try {
                    withTimeout(20_000) {
                        assertTrue(viewModel.canFollowFamily.first { it })
                    }
                } catch (e: TimeoutCancellationException) {
                    throw AssertionError(
                        "Timed out at [canFollowFamily-true]: canFollow=${viewModel.canFollowFamily.value}, " +
                            "avail=${store.isFamilyPreferencesAvailable.first()}, " +
                            "hasOverride=${store.hasAppearanceOverride.first()}",
                        e,
                    )
                }
            }

            // Clearing overrides ("Follow family") returns to family provider values.
            viewModel.clearAppearanceOverrides()
            try {
                withTimeout(20_000) {
                    while (store.hasAppearanceOverride.first() ||
                        store.themeMode.first() != ThemeMode.LIGHT ||
                        store.hintBarStyle.first() != HintBarStyle.OFF ||
                        viewModel.canFollowFamily.value
                    ) {
                        shadowOf(Looper.getMainLooper()).idle()
                        kotlinx.coroutines.delay(10)
                    }
                }
            } catch (e: TimeoutCancellationException) {
                throw AssertionError(
                    "Timed out at [clear-overrides]: theme=${store.themeMode.first()}, " +
                        "hint=${store.hintBarStyle.first()}, canFollow=${viewModel.canFollowFamily.value}, " +
                        "override=${store.themeModeOverride.first()}/${store.hintBarStyleOverride.first()}",
                    e,
                )
            }
            assertEquals(ThemeMode.LIGHT, store.themeMode.first())
            assertEquals(HintBarStyle.OFF, store.hintBarStyle.first())
            assertFalse(viewModel.canFollowFamily.value)
            assertNull(store.themeModeOverride.first())
            assertNull(store.hintBarStyleOverride.first())
        } finally {
            viewModel.viewModelScope.cancel()
            database.close()
            scope.cancel()
        }
    }

    class FakeFamilyPrefsProvider : ContentProvider() {
        companion object {
            var theme: String = "SYSTEM"
            var hint: String = "DEFAULT"
        }

        override fun onCreate(): Boolean = true

        override fun query(
            uri: Uri,
            projection: Array<out String>?,
            selection: String?,
            selectionArgs: Array<out String>?,
            sortOrder: String?,
        ): Cursor = MatrixCursor(FamilyPreferencesContract.PROJECTION).apply {
            addRow(arrayOf(theme, hint))
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    }
}
