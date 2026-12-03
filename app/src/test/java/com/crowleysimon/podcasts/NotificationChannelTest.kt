package com.crowleysimon.podcasts

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.notifications.AndroidEpisodeNotifier
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class NotificationChannelTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @Inject
    lateinit var notifier: AndroidEpisodeNotifier

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun digestChannelIsCreated() {
        notifier.notifyDigest(newEpisodes = 2, podcastCount = 1)

        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = context.getSystemService(NotificationManager::class.java)
        assertNotNull(manager.getNotificationChannel(AndroidEpisodeNotifier.CHANNEL_ID))
    }
}
