package com.crowleysimon.podcasts.ui.screens.settings

import android.content.Context
import androidx.compose.material3.MaterialTheme
import com.crowleysimon.podcasts.testing.robots.RobotKey
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.notifications.NotificationPermission
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.drainMainLooperUntil
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import com.crowleysimon.podcasts.work.RefreshScheduler
import com.crowleysimon.podcasts.testing.testDiagnosticsExporter
import com.crowleysimon.podcasts.testing.testSettingsStore
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import com.crowleysimon.podcasts.testing.robots.SettingsEntryRowsRobot

@RunWith(RobolectricTestRunner::class)
class SettingsEntryRowsTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @get:Rule
    val robot = SettingsEntryRowsRobot()

    private lateinit var scope: CoroutineScope
    private lateinit var context: Context
    private lateinit var database: PodcastsDatabase
    private lateinit var settings: SettingsStore
    private var statsOpened = false
    private var licencesOpened = false

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private class NoOpScheduler : RefreshScheduler {
        override fun schedulePeriodic() = Unit

        override fun refreshNow() = Unit
    }

    private class DeniedPermission : NotificationPermission {
        override fun isGranted(): Boolean = false
    }

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        settings = testSettingsStore(context, scope)
    }

    private val viewModels = mutableListOf<SettingsViewModel>()

    @After
    fun tearDown() {
        viewModels.forEach { it.viewModelScope.cancel() }
        drainMainLooperUntil { viewModels.all { it.viewModelScope.coroutineContext[Job]?.isCompleted == true } }
        runBlocking {
            viewModels.forEach { it.viewModelScope.coroutineContext[Job]?.join() }
        }
        scope.cancel()
        database.close()
    }

    private fun showSettings() {
        val viewModel = SettingsViewModel(
            settings = settings,
            downloads = DownloadRepository(database.podcastDao(), clock, context),
            imageLoader = ImageLoader.Builder(context).build(),
            scheduler = NoOpScheduler(),
            permission = DeniedPermission(),
            diagnostics = testDiagnosticsExporter(context, database, settings, clock, scope),
            clock = clock,
        ).also { viewModels += it }
        robot.setContent {
            MaterialTheme {
                SettingsScreen(
                    onClose = {},
                    onStats = { statsOpened = true },
                    onLicences = { licencesOpened = true },
                    viewModel = viewModel,
                )
            }
        }
        robot.awaitExactText("Theme:", substring = true, timeoutMillis = 5_000)
    }

    @Test
    fun `the stats row opens stats`() {
        showSettings()

        // Wrap up to Version, then Licences, then Stats; OK opens it.
        repeat(3) { robot.pressDirectionUp() }
        robot.assertTextDisplayed("Stats")
        robot.pressDirectionCenter()

        assertTrue(statsOpened)
    }

    @Test
    fun `the licences row opens the licence notes`() {
        showSettings()

        // Wrap up to Version, then Licences; OK opens it.
        repeat(2) { robot.pressDirectionUp() }
        robot.assertTextDisplayed("Open source licences")
        robot.pressDirectionCenter()

        assertTrue(licencesOpened)
    }
}
