package com.crowleysimon.podcasts.testing

import android.annotation.SuppressLint
import android.app.Application
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.impl.WorkManagerImpl
import com.crowleysimon.podcasts.di.TestProductionBindings
import dagger.hilt.android.testing.CustomTestApplication

/**
 * A Hilt test application for flow tests that need the production
 * `WorkManagerRefreshScheduler` on the graph. `HomeViewModel.init` calls
 * `schedulePeriodic()` during the first composition, so WorkManager must be
 * initialized before `MainActivity` launches.
 *
 * WorkManager is a process singleton and other test classes leave it
 * initialized (and sometimes with a closed database); [resetWorkManager]
 * clears the static delegate so this class always starts from a fresh,
 * production-configured instance regardless of test order.
 */
open class WorkManagerTestBaseApplication : Application() {
    override fun onCreate() {
        TestProductionBindings.useRealRefreshScheduler = true
        super.onCreate()
        resetWorkManager()
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(this, Configuration.Builder().build())
        }
    }
}

@CustomTestApplication(WorkManagerTestBaseApplication::class)
interface RealSchedulerTestApp

/**
 * Clears WorkManager's process-wide instances, closing the previous default
 * instance's database first. `setDelegate` alone is not enough: `isInitialized`
 * and `getInstance` fall back to the private `sDefaultInstance`, which a closed
 * database leaves behind. Tests that initialize WorkManager themselves call
 * this before their own initialization and again on teardown, so no test class
 * inherits another's closed database.
 */
@SuppressLint("RestrictedApi")
fun resetWorkManager() {
    runCatching { WorkManagerImpl.getInstance()?.workDatabase?.close() }
    WorkManagerImpl.setDelegate(null)
    runCatching {
        val field = WorkManagerImpl::class.java.getDeclaredField("sDefaultInstance")
        field.isAccessible = true
        field.set(null, null)
    }
}
