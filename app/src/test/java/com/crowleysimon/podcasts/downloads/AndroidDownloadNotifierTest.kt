package com.crowleysimon.podcasts.downloads

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AndroidDownloadNotifierTest {
    private lateinit var context: Context
    private lateinit var manager: NotificationManager
    private lateinit var notifier: AndroidDownloadNotifier

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        manager = context.getSystemService(NotificationManager::class.java)
        notifier = AndroidDownloadNotifier(context)
    }

    private fun titleOf(notification: Notification): String? =
        notification.extras.getString(Notification.EXTRA_TITLE)

    @Test
    fun `the notification aggregates a single active download`() {
        val notification = notifier.notification(activeCount = 1)

        assertEquals(AndroidDownloadNotifier.CHANNEL_ID, notification.channelId)
        assertEquals("Downloading 1 episode", titleOf(notification))
        assertTrue(notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
        val channel = manager.getNotificationChannel(AndroidDownloadNotifier.CHANNEL_ID)
        assertNotNull(channel)
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
    }

    @Test
    fun `the notification pluralises several active downloads`() {
        assertEquals("Downloading 2 episodes", titleOf(notifier.notification(activeCount = 2)))
    }

    @Test
    fun `foreground info carries the aggregate notification and the data sync type`() {
        val info = notifier.foregroundInfo(activeCount = 3)

        assertEquals(AndroidDownloadNotifier.NOTIFICATION_ID, info.notificationId)
        assertEquals(ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC, info.foregroundServiceType)
        assertEquals("Downloading 3 episodes", titleOf(info.notification))
    }
}
