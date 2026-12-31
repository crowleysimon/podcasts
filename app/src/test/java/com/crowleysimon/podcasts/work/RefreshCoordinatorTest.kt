package com.crowleysimon.podcasts.work

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.testing.testSettingsStore
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RefreshCoordinatorTest {
    private lateinit var database: PodcastsDatabase
    private lateinit var scope: TestScope

    private val gate = CompletableDeferred<Unit>()
    private var refreshCalls = 0
    private val refresher = object : Refresher {
        override suspend fun refreshAll(): RefreshSummary {
            refreshCalls++
            gate.await()
            return RefreshSummary(newEpisodes = 1, failedPodcasts = 0)
        }
        override suspend fun refreshFeed(podcastId: String): RefreshSummary = RefreshSummary(0, 0)
    }
    private var scheduleCalls = 0
    private val scheduler = object : RefreshScheduler {
        override fun schedulePeriodic() { scheduleCalls++ }
        override fun refreshNow() = Unit
    }

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries().setQueryExecutor { it.run() }.build()
        scope = TestScope(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        gate.complete(Unit)
        database.close()
        scope.cancel()
    }

    private fun coordinator(refresher: Refresher = this.refresher): RefreshCoordinator {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = PodcastRepository(
            database.podcastDao(),
            Clock.fixed(Instant.EPOCH, ZoneId.of("UTC")),
        )
        return RefreshCoordinator(
            refresher = refresher,
            scheduler = scheduler,
            podcasts = repository,
            settings = testSettingsStore(context, scope),
            clock = Clock.systemUTC(),
            scope = scope,
        )
    }

    @Test
    fun `startup registers periodic work once outside Home`() = scope.runTest {
        val coordinator = coordinator()

        coordinator.onApplicationCreate()
        coordinator.onApplicationCreate()

        assertEquals(1, scheduleCalls)
        assertEquals(RefreshJobState(), coordinator.state.value)
    }

    @Test
    fun `concurrent callers join one shared job with stable identity and outcome`() = scope.runTest {
        val coordinator = coordinator()

        val first = async { coordinator.refreshAll() }
        runCurrent()
        val running = coordinator.state.value
        val second = async { coordinator.refreshAll() }
        runCurrent()
        assertEquals(1, refreshCalls)
        assertEquals(true, running.running)
        assertEquals(1L, running.jobId)

        gate.complete(Unit)
        assertSame(first.await(), second.await())
        assertSame(first.await(), coordinator.state.value.outcome)
        assertEquals(running.jobId, coordinator.state.value.jobId)
        assertEquals(false, coordinator.state.value.running)
    }

    @Test
    fun `application outcome survives replacement of transient observer`() = scope.runTest {
        val coordinator = coordinator()
        val refresh = async { coordinator.refreshAll() }
        gate.complete(Unit)
        refresh.await()

        val observedByNewHome = coordinator.state.value

        assertSame(refresh.await(), observedByNewHome.outcome)
        assertEquals(refreshCalls, 1)
    }

    @Test
    fun `a later refresh runs again after an immediately completed job`() = scope.runTest {
        var calls = 0
        val immediate = object : Refresher {
            override suspend fun refreshAll(): RefreshSummary {
                calls++
                return RefreshSummary(newEpisodes = calls, failedPodcasts = 0)
            }

            override suspend fun refreshFeed(podcastId: String): RefreshSummary = RefreshSummary(0, 0)
        }
        val coordinator = coordinator(immediate)

        val first = coordinator.refreshAll()
        val second = coordinator.refreshAll()

        assertEquals(2, calls)
        assertEquals(1, first.newEpisodes)
        assertEquals(2, second.newEpisodes)
        assertSame(second, coordinator.state.value.outcome)
    }
}
