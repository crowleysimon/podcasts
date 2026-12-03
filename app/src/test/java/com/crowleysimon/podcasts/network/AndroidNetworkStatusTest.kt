package com.crowleysimon.podcasts.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkInfo
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowConnectivityManager
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo

@RunWith(RobolectricTestRunner::class)
class AndroidNetworkStatusTest {
    private lateinit var context: Context
    private lateinit var connectivity: ConnectivityManager
    private lateinit var shadow: ShadowConnectivityManager
    private lateinit var status: AndroidNetworkStatus

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        connectivity = context.getSystemService(ConnectivityManager::class.java)
        shadow = shadowOf(connectivity)
        status = AndroidNetworkStatus(context)
    }

    private fun activeNetwork(): Network = connectivity.activeNetwork!!

    private fun connect(type: Int, vararg capabilities: Int) {
        shadow.setActiveNetworkInfo(
            ShadowNetworkInfo.newInstance(NetworkInfo.DetailedState.CONNECTED, type, 0, true, true),
        )
        if (capabilities.isNotEmpty()) {
            val networkCapabilities = ShadowNetworkCapabilities.newInstance()
            capabilities.forEach { shadowOf(networkCapabilities).addCapability(it) }
            shadow.setNetworkCapabilities(activeNetwork(), networkCapabilities)
        }
    }

    @Test
    fun `an unmetered network with internet is unmetered`() {
        connect(
            ConnectivityManager.TYPE_WIFI,
            NetworkCapabilities.NET_CAPABILITY_INTERNET,
            NetworkCapabilities.NET_CAPABILITY_NOT_METERED,
        )

        assertTrue(status.isUnmetered())
    }

    @Test
    fun `a metered network is not unmetered`() {
        connect(
            ConnectivityManager.TYPE_MOBILE,
            NetworkCapabilities.NET_CAPABILITY_INTERNET,
        )

        assertFalse(status.isUnmetered())
    }

    @Test
    fun `a network without internet capability is not unmetered`() {
        connect(
            ConnectivityManager.TYPE_WIFI,
            NetworkCapabilities.NET_CAPABILITY_NOT_METERED,
        )

        assertFalse(status.isUnmetered())
    }

    @Test
    fun `an active network without capabilities is not unmetered`() {
        connect(ConnectivityManager.TYPE_WIFI)

        assertFalse(status.isUnmetered())
    }

    @Test
    fun `no active network is not unmetered`() {
        shadow.setActiveNetworkInfo(null)

        assertFalse(status.isUnmetered())
    }
}
