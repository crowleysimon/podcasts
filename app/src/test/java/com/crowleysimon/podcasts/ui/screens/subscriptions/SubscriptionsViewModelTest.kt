package com.crowleysimon.podcasts.ui.screens.subscriptions

import androidx.lifecycle.viewModelScope
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.testing.MainDispatcherRule
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SubscriptionsViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private lateinit var database: PodcastsDatabase
    private lateinit var podcasts: PodcastRepository

    private val clock = Clock.fixed(Instant.parse("2026-09-13T10:00:00Z"), ZoneId.of("UTC"))

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, PodcastsDatabase::class.java)
            .allowMainThreadQueries()
            .setQueryExecutor { it.run() }
            .build()
        podcasts = PodcastRepository(database.podcastDao(), clock)
    }

    private val viewModels = mutableListOf<SubscriptionsViewModel>()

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

    private fun viewModel() = SubscriptionsViewModel(podcasts).also { viewModels += it }

    @Test
    fun `the empty state waits for the first emission`() = runTest {
        val vm = viewModel()

        assertFalse(vm.loaded.value)
        val job = launch { vm.shows.collect {} }
        advanceUntilIdle()

        assertTrue(vm.loaded.value)
        assertTrue(vm.shows.value.isEmpty())
        job.cancel()
    }

    @Test
    fun `subscribed shows are exposed once loaded`() = runTest {
        podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
        val vm = viewModel()

        val job = launch { vm.shows.collect {} }
        advanceUntilIdle()

        assertEquals(listOf("Show"), vm.shows.value.map { it.podcast.title })
        job.cancel()
    }
}
