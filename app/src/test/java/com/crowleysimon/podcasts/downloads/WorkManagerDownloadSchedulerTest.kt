package com.crowleysimon.podcasts.downloads

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.BackoffPolicy
import androidx.work.NetworkType
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.impl.WorkManagerImpl
import androidx.work.impl.model.WorkSpec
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WorkManagerDownloadSchedulerTest {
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

    private fun scheduler(): WorkManagerDownloadScheduler =
        WorkManagerDownloadScheduler(context, settings, scope)

    private fun specOf(info: WorkInfo): WorkSpec =
        (workManager as WorkManagerImpl).workDatabase.workSpecDao()
            .getWorkSpec(info.id.toString())!!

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

    @Test
    fun `enqueue is a connected one-time work carrying the episode input`() {
        scheduler().enqueue("e1", expedited = false)

        val info = awaitUniqueWork("download-e1")
        val spec = specOf(info)

        assertNull(info.periodicityInfo)
        assertEquals(NetworkType.CONNECTED, info.constraints.requiredNetworkType)
        assertTrue(info.constraints.requiresStorageNotLow())
        assertEquals("e1", spec.input.getString(DownloadWorker.KEY_EPISODE_ID))
        assertFalse(spec.input.getBoolean(DownloadWorker.KEY_FOREGROUND, true))
        assertFalse(spec.expedited)
    }

    @Test
    fun `wifi only enqueues unmetered work`() {
        runBlocking { settings.setWifiOnly(true) }
        scheduler().enqueue("e1", expedited = false)

        val info = awaitUniqueWork("download-e1")

        assertEquals(NetworkType.UNMETERED, info.constraints.requiredNetworkType)
        assertTrue(info.constraints.requiresStorageNotLow())
    }

    @Test
    fun `expedited downloads run in the foreground with a non-expedited fallback`() {
        scheduler().enqueue("e1", expedited = true)

        val info = awaitUniqueWork("download-e1")
        val spec = specOf(info)

        assertTrue(spec.input.getBoolean(DownloadWorker.KEY_FOREGROUND, false))
        assertTrue(spec.expedited)
        assertEquals(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST, spec.outOfQuotaPolicy)
    }

    @Test
    fun `downloads use exponential backoff starting at thirty seconds`() {
        scheduler().enqueue("e1", expedited = false)

        val spec = specOf(awaitUniqueWork("download-e1"))

        assertEquals(BackoffPolicy.EXPONENTIAL, spec.backoffPolicy)
        assertEquals(30_000L, spec.backoffDelayDuration)
    }

    @Test
    fun `enqueue keeps the first request for the same episode`() {
        val scheduler = scheduler()
        scheduler.enqueue("e1", expedited = false)
        val first = specOf(awaitUniqueWork("download-e1"))
        assertFalse(first.expedited)

        scheduler.enqueue("e1", expedited = true)
        scheduler.enqueue("e2", expedited = true)
        awaitUniqueWork("download-e2")

        assertEquals(
            1,
            workManager.getWorkInfosForUniqueWork("download-e1").get().size,
        )
        assertFalse(specOf(awaitUniqueWork("download-e1")).expedited)
    }

    @Test
    fun `cancel cancels the unique work for the episode`() {
        val scheduler = scheduler()
        scheduler.enqueue("e1", expedited = false)
        awaitUniqueWork("download-e1")

        scheduler.cancel("e1")

        runBlocking {
            withTimeout(5_000) {
                while (
                    workManager.getWorkInfosForUniqueWork("download-e1").get()
                        .singleOrNull()?.state != WorkInfo.State.CANCELLED
                ) {
                    delay(20)
                }
            }
        }
        assertEquals(
            WorkInfo.State.CANCELLED,
            workManager.getWorkInfosForUniqueWork("download-e1").get().single().state,
        )
    }
}
