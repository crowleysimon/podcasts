package com.crowleysimon.podcasts.notifications

fun interface NotificationPermission {
    fun isGranted(): Boolean
}
