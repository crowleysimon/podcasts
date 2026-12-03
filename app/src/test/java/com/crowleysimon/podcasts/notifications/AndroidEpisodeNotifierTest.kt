package com.crowleysimon.podcasts.notifications

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class AndroidEpisodeNotifierTest {
    private lateinit var context: Context
    private lateinit var manager: NotificationManager
    private lateinit var notifier: AndroidEpisodeNotifier

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        manager = context.getSystemService(NotificationManager::class.java)
        notifier = AndroidEpisodeNotifier(context)
    }

    private fun postedNotification(): Notification =
        shadowOf(manager).activeNotifications.single().notification

    @Test
    fun `the digest uses the new episodes channel and pluralises the counts`() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        notifier.notifyDigest(newEpisodes = 2, podcastCount = 3)

        val notification = postedNotification()
        assertEquals(AndroidEpisodeNotifier.CHANNEL_ID, notification.channelId)
        assertEquals("New episodes", notification.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(
            "2 new episodes from 3 shows",
            notification.extras.getString(Notification.EXTRA_TEXT),
        )
        assertNotNull(manager.getNotificationChannel(AndroidEpisodeNotifier.CHANNEL_ID))
    }

    @Test
    fun `singular counts read naturally`() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        notifier.notifyDigest(newEpisodes = 1, podcastCount = 2)

        assertEquals(
            "1 new episode from 2 shows",
            postedNotification().extras.getString(Notification.EXTRA_TEXT),
        )
    }

    @Test
    fun `no notification is posted without the permission`() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

        notifier.notifyDigest(newEpisodes = 2, podcastCount = 1)

        assertEquals(0, shadowOf(manager).activeNotifications.size)
    }

    @Test
    fun `the digest replaces the previous notification`() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        notifier.notifyDigest(newEpisodes = 2, podcastCount = 1)
        notifier.notifyDigest(newEpisodes = 1, podcastCount = 1)

        val active = shadowOf(manager).activeNotifications.single()
        assertEquals(AndroidEpisodeNotifier.NOTIFICATION_ID, active.id)
        assertEquals(
            "1 new episode from 1 show",
            active.notification.extras.getString(Notification.EXTRA_TEXT),
        )
    }
}
