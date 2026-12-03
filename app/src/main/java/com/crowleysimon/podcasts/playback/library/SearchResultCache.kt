package com.crowleysimon.podcasts.playback.library

internal class SearchResultCache(private val library: LibrarySource) {
    private val results = mutableMapOf<String, List<LibraryEntry>>()

    suspend fun search(query: String): List<LibraryEntry> {
        val key = query.trim()
        if (key.isEmpty()) {
            results.clear()
            return emptyList()
        }
        return try {
            library.search(key).also { results[key] = it }
        } catch (throwable: Throwable) {
            results.remove(key)
            throw throwable
        }
    }

    suspend fun page(query: String, page: Int, pageSize: Int): List<LibraryEntry> {
        val key = query.trim()
        if (key.isEmpty()) return emptyList()
        val all = results[key] ?: search(key)
        return all.page(page, pageSize)
    }

    private fun <T> List<T>.page(page: Int, pageSize: Int): List<T> {
        val size = pageSize.coerceAtLeast(1)
        val offset = page.coerceAtLeast(0).toLong() * size
        if (offset >= this.size.toLong()) return emptyList()
        return drop(offset.toInt()).take(size)
    }
}
