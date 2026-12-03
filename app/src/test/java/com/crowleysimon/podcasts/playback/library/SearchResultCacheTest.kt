package com.crowleysimon.podcasts.playback.library

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Test

class SearchResultCacheTest {
    private val entries = listOf(
        LibraryEntry(id = "episode:e1", title = "One", isPlayable = true, audioUrl = "https://example.com/1.mp3"),
        LibraryEntry(id = "episode:e2", title = "Two", isPlayable = true, audioUrl = "https://example.com/2.mp3"),
        LibraryEntry(id = "episode:e3", title = "Three", isPlayable = true, audioUrl = "https://example.com/3.mp3"),
    )

    private class RecordingLibrary(var results: List<LibraryEntry> = emptyList()) : LibrarySource {
        var searches = 0
        var lastQuery: String? = null
        var failure: Throwable? = null

        override suspend fun root() = emptyList<LibraryEntry>()

        override suspend fun children(parentId: String, page: Int, pageSize: Int) = emptyList<LibraryEntry>()

        override suspend fun item(id: String): LibraryEntry? = null

        override suspend fun search(query: String): List<LibraryEntry> {
            searches++
            lastQuery = query
            failure?.let { throw it }
            return results
        }
    }

    @Test
    fun searchCachesTheResultsForTheQuery() = runTest {
        val library = RecordingLibrary(entries)
        val cache = SearchResultCache(library)

        assertEquals(entries, cache.search("one"))
        assertEquals(entries, cache.page("one", 0, 10))
        assertEquals(1, library.searches)
        assertEquals("one", library.lastQuery)
    }

    @Test
    fun pageRunsTheSearchWhenTheQueryIsNotCached() = runTest {
        val library = RecordingLibrary(entries)
        val cache = SearchResultCache(library)

        assertEquals(entries, cache.page("one", 0, 10))
        assertEquals(1, library.searches)
        assertEquals("one", library.lastQuery)
    }

    @Test
    fun pageSlicesTheCachedResults() = runTest {
        val library = RecordingLibrary(entries)
        val cache = SearchResultCache(library)
        cache.search("one")

        assertEquals(listOf(entries[1]), cache.page("one", 1, 1))
        assertEquals(1, library.searches)
    }

    @Test
    fun searchReplacesTheCachedResultsForTheQuery() = runTest {
        val library = RecordingLibrary(entries)
        val cache = SearchResultCache(library)
        cache.search("one")
        val refreshed = listOf(entries.first())
        library.results = refreshed

        assertEquals(refreshed, cache.search("one"))
        assertEquals(refreshed, cache.page("one", 0, 10))
        assertEquals(2, library.searches)
    }

    @Test
    fun emptyQueryClearsEveryCachedQuery() = runTest {
        val library = RecordingLibrary(entries)
        val cache = SearchResultCache(library)
        cache.search("one")
        cache.search("two")

        assertEquals(emptyList<LibraryEntry>(), cache.search("  "))
        cache.page("one", 0, 10)
        cache.page("two", 0, 10)
        assertEquals(4, library.searches)
    }

    @Test
    fun failedSearchDoesNotServeStaleResults() = runTest {
        val library = RecordingLibrary(entries)
        val cache = SearchResultCache(library)
        cache.search("one")
        library.failure = IllegalStateException("boom")
        try {
            cache.search("one")
            fail("Expected the failed search to throw")
        } catch (expected: IllegalStateException) {
            assertEquals("boom", expected.message)
        }

        library.failure = null
        val refreshed = listOf(entries.first())
        library.results = refreshed
        assertEquals(refreshed, cache.page("one", 0, 10))
        assertEquals(3, library.searches)
    }
}
