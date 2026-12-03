package com.crowleysimon.podcasts.downloads

import android.app.Notification
import androidx.work.ForegroundInfo

interface DownloadNotifier {
    fun notification(activeCount: Int): Notification
    fun foregroundInfo(activeCount: Int): ForegroundInfo
}
