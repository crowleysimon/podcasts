package com.crowleysimon.podcasts.work

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.testing.WorkManagerTestInitHelper
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.testSettingsStore
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WorkManagerRefreshSchedulerTest {
    private lateinit var context: Context
    private lateinit var workManager: WorkManager
    private lateinit var settings: SettingsStore
    private val executor = Executors.newSingleThreadExecutor()
    private val scope = CoroutineScope(SupervisorJob() + executor.asCoroutineDispatcher())

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        workManager = WorkManager.getInstance(context)
        settings = testSettingsStore(context, scope)
    }

    @After
    fun tearDown() {
        scope.cancel()
        executor.shutdown()
        WorkManagerTestInitHelper.closeWorkDatabase()
    }

    private fun scheduler(): WorkManagerRefreshScheduler =
        WorkManagerRefreshScheduler(context, settings, scope)

    private fun awaitUniqueWork(name: String): WorkInfo = runBlocking {
        withTimeout(5_000) {
            var info: WorkInfo? = null
            while (info == null) {
                info = workManager.getWorkInfosForUniqueWork(name).get().firstOrNull()
                if (info == null) delay(20)
            }
            info
        }
    }

    private fun awaitOneTimeWork(): WorkInfo = runBlocking {
        withTimeout(5_000) {
            val query = WorkQuery.Builder.fromStates(listOf(WorkInfo.State.ENQUEUED)).build()
            var info: WorkInfo? = null
            while (info == null) {
                info = workManager.getWorkInfos(query).get().firstOrNull()
                if (info == null) delay(20)
            }
            info
        }
    }

    private fun awaitInterval(name: String, millis: Long) = runBlocking {
        withTimeout(5_000) {
            while (
                workManager.getWorkInfosForUniqueWork(name).get()
                    .singleOrNull()?.periodicityInfo?.repeatIntervalMillis != millis
            ) {
                delay(20)
            }
        }
    }

    @Test
    fun `periodic refresh is connected and uses the configured interval`() {
        runBlocking { settings.setRefreshIntervalMinutes(30) }
        scheduler().schedulePeriodic()

        val info = awaitUniqueWork("podcasts-refresh")

        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
        assertEquals(30L * 60_000, info.periodicityInfo!!.repeatIntervalMillis)
    }

    @Test
    fun `periodic refresh floors the interval at fifteen minutes`() {
        runBlocking { settings.setRefreshIntervalMinutes(5) }
        scheduler().schedulePeriodic()

        val info = awaitUniqueWork(WorkManagerRefreshScheduler.WORK_NAME)

        assertEquals(15L * 60_000, info.periodicityInfo!!.repeatIntervalMillis)
    }

    @Test
    fun `scheduling again updates the same unique work`() {
        runBlocking { settings.setRefreshIntervalMinutes(30) }
        val scheduler = scheduler()
        scheduler.schedulePeriodic()
        awaitUniqueWork(WorkManagerRefreshScheduler.WORK_NAME)

        runBlocking { settings.setRefreshIntervalMinutes(120) }
        scheduler.schedulePeriodic()
        awaitInterval(WorkManagerRefreshScheduler.WORK_NAME, 120L * 60_000)

        assertEquals(
            1,
            workManager.getWorkInfosForUniqueWork(WorkManagerRefreshScheduler.WORK_NAME).get().size,
        )
    }

    @Test
    fun `wifi only periodic refresh requires an unmetered network`() {
        runBlocking { settings.setWifiOnly(true) }
        scheduler().schedulePeriodic()

        val info = awaitUniqueWork(WorkManagerRefreshScheduler.WORK_NAME)

        assertEquals(NetworkType.UNMETERED, info.constraints.requiredNetworkType)
    }

    @Test
    fun `refresh now enqueues a one-time connected work`() {
        scheduler().refreshNow()

        val info = awaitOneTimeWork()

        assertNull(info.periodicityInfo)
        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
    }

    @Test
    fun `wifi only refresh now requires an unmetered network`() {
        runBlocking { settings.setWifiOnly(true) }
        scheduler().refreshNow()

        val info = awaitOneTimeWork()

        assertNull(info.periodicityInfo)
        assertEquals(NetworkType.UNMETERED, info.constraints.requiredNetworkType)
    }
}
