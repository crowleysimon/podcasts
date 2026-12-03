package com.crowleysimon.podcasts.data

import java.time.Clock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Singleton
class QueueRepository @Inject constructor(
    private val dao: PodcastDao,
    private val clock: Clock,
) {
    private val mutex = Mutex()

    fun observeQueueEntries(): Flow<List<QueueListItem>> = dao.observeQueueEntries()

    suspend fun queueEntries(): List<QueueListItem> = dao.queueEntries()

    suspend fun queueCount(): Int = dao.queueCount()

    suspend fun isQueued(episodeId: String): Boolean = dao.queueCountForEpisode(episodeId) > 0

    suspend fun enqueue(episodeId: String) = mutate { items ->
        if (items.any { it.episodeId == episodeId }) items
        else items + newItem(episodeId)
    }

    suspend fun playNext(episodeId: String, currentIndex: Int) = mutate { items ->
        val without = items.filterNot { it.episodeId == episodeId }
        val index = (currentIndex + 1).coerceIn(0, without.size)
        without.toMutableList().apply { add(index, newItem(episodeId)) }
    }

    suspend fun playNow(episodeId: String) = mutate { items ->
        listOf(newItem(episodeId)) + items.filterNot { it.episodeId == episodeId }
    }

    suspend fun moveToTop(episodeId: String) = playNow(episodeId)

    suspend fun moveUp(episodeId: String) = mutate { swap(it, episodeId, -1) }

    suspend fun moveDown(episodeId: String) = mutate { swap(it, episodeId, 1) }

    suspend fun remove(episodeId: String) = mutate { items ->
        items.filterNot { it.episodeId == episodeId }
    }

    suspend fun clear() = mutate { emptyList() }

    private suspend fun mutate(transform: (List<QueueItemEntity>) -> List<QueueItemEntity>) {
        mutex.withLock {
            val current = dao.queueItems()
            val next = transform(current)
            if (next.map { it.episodeId } == current.map { it.episodeId }) return@withLock
            dao.replaceQueue(next.mapIndexed { index, item -> item.copy(position = index) })
        }
    }

    private fun newItem(episodeId: String): QueueItemEntity =
        QueueItemEntity(
            id = UUID.randomUUID().toString(),
            episodeId = episodeId,
            position = 0,
            addedAt = clock.millis(),
        )

    private fun swap(
        items: List<QueueItemEntity>,
        episodeId: String,
        delta: Int,
    ): List<QueueItemEntity> {
        val index = items.indexOfFirst { it.episodeId == episodeId }
        if (index < 0) return items
        val target = index + delta
        if (target !in items.indices) return items
        return items.toMutableList().apply { add(target, removeAt(index)) }
    }
}
