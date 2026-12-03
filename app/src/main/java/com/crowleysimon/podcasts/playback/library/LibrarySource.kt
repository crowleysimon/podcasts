package com.crowleysimon.podcasts.playback.library

interface LibrarySource {
    suspend fun root(): List<LibraryEntry>
    suspend fun children(parentId: String, page: Int, pageSize: Int): List<LibraryEntry>
    suspend fun item(id: String): LibraryEntry?
    suspend fun search(query: String): List<LibraryEntry>
}
