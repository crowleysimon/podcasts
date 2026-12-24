package com.crowleysimon.podcasts.ui.screens.opml

import androidx.lifecycle.viewModelScope
import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.feed.OpmlExporter
import com.crowleysimon.podcasts.feed.OpmlImporter
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import com.crowleysimon.podcasts.work.RefreshScheduler
import com.crowleysimon.podcasts.work.RefreshSummary
import com.crowleysimon.podcasts.work.Refresher
import java.io.File
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OpmlViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository
    private lateinit var importer: OpmlImporter
    private lateinit var context: Context
    private lateinit var scheduler: FakeScheduler

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    private val opml = """
        <?xml version="1.0"?>
        <opml version="2.0">
          <body>
            <outline type="rss" text="Example" xmlUrl="https://example.com/feed"/>
            <outline type="rss" text="Insecure" xmlUrl="http://insecure.example/feed"/>
          </body>
        </opml>
    """.trimIndent()

    private val duplicateOpml = """
        <?xml version="1.0"?>
        <opml version="2.0">
          <body>
            <outline type="rss" text="Insecure" xmlUrl="http://insecure.example/feed"/>
            <outline type="rss" text="Insecure again" xmlUrl="HTTP://INSECURE.example/feed/"/>
          </body>
        </opml>
    """.trimIndent()

    private class FakeScheduler : RefreshScheduler {
        var refreshNowCalls = 0

        override fun schedulePeriodic() = Unit

        override fun refreshNow() {
            refreshNowCalls++
        }
    }

    private class FakeRefresher : Refresher {
        override suspend fun refreshAll(): RefreshSummary = RefreshSummary(0, 0)

        override suspend fun refreshFeed(podcastId: String): RefreshSummary = RefreshSummary(0, 0)
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
        importer = OpmlImporter(podcasts)
        scheduler = FakeScheduler()
    }

    private val viewModels = mutableListOf<OpmlViewModel>()

    @After
    fun tearDown() {
        runBlocking {
            viewModels.forEach { vm ->
                vm.viewModelScope.cancel()
                vm.viewModelScope.coroutineContext[Job]?.join()
            }
        }
        database.close()
    }

    private fun viewModel(
        log: com.crowleysimon.podcasts.diagnostics.DiagnosticLog = com.crowleysimon.podcasts.diagnostics.DiagnosticLog.NoOp,
    ): OpmlViewModel = OpmlViewModel(
        importer = importer,
        exporter = OpmlExporter(podcasts),
        scheduler = scheduler,
        refresher = FakeRefresher(),
        log = log,
    ).also { viewModels += it }

    @Test
    fun `retrying a failed import row subscribes it and clears the row`() = runBlocking {
        val file = File(context.cacheDir, "import.opml").apply { writeText(opml) }
        val vm = viewModel()

        vm.import(context.contentResolver, Uri.fromFile(file))
        val failed = withTimeout(10_000) {
            vm.status.first { it?.contains("failed") == true }
            vm.failedFeeds.first { it.isNotEmpty() }.single()
        }
        assertEquals("Insecure", failed.title)

        vm.retry(failed)

        withTimeout(10_000) {
            assertTrue(vm.failedFeeds.first { it.isEmpty() }.isEmpty())
            assertEquals("Added Insecure", vm.status.first { it == "Added Insecure" })
        }
        assertEquals(
            "https://insecure.example/feed",
            podcasts.getPodcastByUrl("https://insecure.example/feed")!!.feedUrl,
        )
    }

    @Test
    fun `duplicate failed feeds collapse to one retry row`() = runTest {
        val file = File(context.cacheDir, "duplicates.opml").apply { writeText(duplicateOpml) }
        val vm = viewModel()

        vm.import(context.contentResolver, Uri.fromFile(file))
        vm.status.first { it?.contains("failed") == true }
        val failed = vm.failedFeeds.first { it.isNotEmpty() }

        assertEquals(1, failed.size)

        vm.retry(failed.single())

        assertTrue(vm.failedFeeds.first { it.isEmpty() }.isEmpty())
        assertEquals("Added Insecure", vm.status.value)
    }

    @Test
    fun `a successful retry enqueues a refresh`() = runTest {
        val file = File(context.cacheDir, "refresh.opml").apply { writeText(opml) }
        val vm = viewModel()
        vm.import(context.contentResolver, Uri.fromFile(file))
        vm.status.first { it?.contains("failed") == true }
        val failed = vm.failedFeeds.first { it.isNotEmpty() }.single()
        val before = scheduler.refreshNowCalls

        vm.retry(failed)
        vm.failedFeeds.first { it.isEmpty() }

        assertEquals(before + 1, scheduler.refreshNowCalls)
    }

    @Test
    fun `a repository failure during retry is surfaced`() = runTest {
        val file = File(context.cacheDir, "failure.opml").apply { writeText(opml) }
        val log = com.crowleysimon.podcasts.testing.RecordingLog()
        val vm = viewModel(log)
        vm.import(context.contentResolver, Uri.fromFile(file))
        val failed = vm.failedFeeds.first { it.isNotEmpty() }.single()

        database.openHelper.writableDatabase.execSQL("DROP TABLE podcasts")
        vm.retry(failed)
        val status = vm.status.first { it == "Retry failed" }

        assertEquals("Retry failed", status)
        assertEquals(false, vm.statusOk.value)
        assertTrue(vm.failedFeeds.value.contains(failed))
        val text = log.read()
        assertTrue("failed feed missing from:\n$text", text.contains("Insecure"))
        assertTrue("cause missing from:\n$text", text.contains("podcasts"))
    }

    @Test
    fun `a finished refresh summary clears itself after a few seconds`() = runTest {
        val vm = viewModel()

        vm.refreshNow()
        assertEquals("0 new · 0 failed", vm.status.value)

        advanceTimeBy(5_001)

        assertNull(vm.status.value)
    }

    @Test
    fun `a new action keeps its status past the previous timeout`() = runTest {
        val vm = viewModel()

        vm.refreshNow()
        advanceTimeBy(3_000)

        vm.refreshNow()
        assertEquals("0 new · 0 failed", vm.status.value)

        advanceTimeBy(2_001)
        assertEquals("0 new · 0 failed", vm.status.value)

        advanceTimeBy(3_000)
        assertNull(vm.status.value)
    }
}
