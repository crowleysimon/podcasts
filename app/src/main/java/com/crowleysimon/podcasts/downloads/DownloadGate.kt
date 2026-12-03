package com.crowleysimon.podcasts.downloads

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Semaphore

@Singleton
class DownloadGate @Inject constructor() {
    private val semaphore = Semaphore(permits = 2, acquiredPermits = 0)

    suspend fun <T> withPermit(block: suspend () -> T): T {
        semaphore.acquire()
        return try {
            block()
        } finally {
            semaphore.release()
        }
    }
}
