package com.crowleysimon.podcasts.ui.format

import android.content.Context
import com.crowleysimon.podcasts.R
import java.time.Duration

object Formatters {
    /**
     * Compact relative time for a dense list. The strings are resources so they
     * can be translated, but the format stays short: "5m" rather than
     * "5 min ago", because a row has little width to spend.
     */
    fun relativeTime(context: Context, epochMillis: Long, now: Long): String {
        val duration = Duration.ofMillis((now - epochMillis).coerceAtLeast(0))
        return when {
            duration.toMinutes() < 1 -> context.getString(R.string.time_now)
            duration.toHours() < 1 ->
                context.getString(R.string.time_minutes_short, duration.toMinutes())
            duration.toDays() < 1 ->
                context.getString(R.string.time_hours_short, duration.toHours())
            duration.toDays() < 7 ->
                context.getString(R.string.time_days_short, duration.toDays())
            else -> context.getString(R.string.time_weeks_short, duration.toDays() / 7)
        }
    }

    fun relativeTimeAgo(context: Context, epochMillis: Long, now: Long): String {
        val relative = relativeTime(context, epochMillis, now)
        return if (relative == context.getString(R.string.time_now)) {
            context.getString(R.string.time_just_now)
        } else {
            context.getString(R.string.time_ago_short, relative)
        }
    }

    fun duration(seconds: Long?): String {
        if (seconds == null || seconds <= 0) return ""
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val secs = seconds % 60
        return if (hours > 0) {
            "%d:%02d:%02d".format(hours, minutes, secs)
        } else {
            "%d:%02d".format(minutes, secs)
        }
    }

    fun remaining(seconds: Long): String {
        val total = seconds.coerceAtLeast(0)
        return when {
            total < 60 -> "<1m"
            total < 3600 -> "${total / 60}m"
            else -> {
                val hours = total / 3600
                val minutes = (total % 3600) / 60
                if (minutes == 0L) "${hours}h" else "${hours}h ${minutes}m"
            }
        }
    }

    fun bytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "%.1f KB".format(bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> "%.1f MB".format(bytes / (1024.0 * 1024))
        else -> "%.1f GB".format(bytes / (1024.0 * 1024 * 1024))
    }

    fun countdown(remainingMs: Long): String {
        val total = (remainingMs / 1000).coerceAtLeast(0)
        return "%d:%02d".format(total / 60, total % 60)
    }

    fun statDuration(ms: Long): String {
        val seconds = (ms / 1000).coerceAtLeast(0)
        return when {
            seconds < 60 -> "$seconds s"
            seconds < 3_600 -> "${seconds / 60} min"
            seconds < 86_400 -> {
                val hours = seconds / 3_600
                val minutes = (seconds % 3_600) / 60
                if (minutes == 0L) "$hours h" else "$hours h $minutes m"
            }

            else -> {
                val days = seconds / 86_400
                val hours = (seconds % 86_400) / 3_600
                if (hours == 0L) "$days d" else "$days d $hours h"
            }
        }
    }
}
