package com.crowleysimon.podcasts.data

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow

@Singleton
class ListeningStatsRepository @Inject constructor(
    private val dao: ListeningSessionDao,
) {
    suspend fun record(session: ListeningSessionEntity) = dao.insert(session)

    fun observeTotals(): Flow<ListeningTotals> = dao.observeTotals()
}
