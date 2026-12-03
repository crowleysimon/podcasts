package com.crowleysimon.podcasts.work

interface RefreshScheduler {
    fun schedulePeriodic()
    fun refreshNow()
}
