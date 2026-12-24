package com.crowleysimon.podcasts.diagnostics

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.Clock
import java.time.Instant
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Builds the plain-text diagnostics report written by Settings' "Export logs"
 * row: current app/device state, per-show refresh outcomes and errors, failed
 * downloads, playback/queue state, then the stored event log.
 */
@Singleton
class DiagnosticsExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val log: DiagnosticLog,
    private val podcasts: PodcastRepository,
    private val downloads: DownloadRepository,
    private val settings: SettingsStore,
    private val queue: QueueRepository,
    private val connection: PlaybackConnection,
    private val clock: Clock,
) {
    suspend fun generate(): String {
        val generatedAt = DateTimeFormatter.ISO_INSTANT.format(clock.instant())
        val shows = podcasts.observePodcasts().first()
        val failedDownloads = downloads.observeFailed().first()
        val queueEntries = queue.queueEntries()
        val playback = connection.state.value
        val appInfo = appInfo()

        val report = buildString {
            appendLine("=== Podcasts diagnostics ===")
            appendLine("Generated: $generatedAt")
            appendLine("App: ${appInfo.versionName} (${appInfo.versionCode}), debuggable=${appInfo.debuggable}")
            appendLine(
                "Device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            )
            appendLine()

            appendLine("=== Playback ===")
            appendLine("currentEpisodeId=${playback.currentEpisodeId ?: "-"}")
            appendLine("isPlaying=${playback.isPlaying}")
            appendLine("positionMs=${playback.positionMs}")
            appendLine("durationMs=${playback.durationMs}")
            appendLine()

            appendLine("=== Settings ===")
            appendLine("themeMode=${settings.themeMode.first().name}")
            appendLine("hintBarStyle=${settings.hintBarStyle.first().name}")
            appendLine("refreshIntervalMinutes=${settings.refreshIntervalMinutes.first()}")
            appendLine("wifiOnly=${settings.wifiOnly.first()}")
            appendLine("notificationsEnabled=${settings.notificationsEnabled.first()}")
            appendLine("autoDownloadCount=${settings.autoDownloadCount.first()}")
            appendLine("autoCleanupPlayed=${settings.autoCleanupPlayed.first()}")
            appendLine("smartDownload=${settings.smartDownload.first()}")
            appendLine("storageCapBytes=${settings.storageCapBytes.first()}")
            appendLine("defaultSpeed=${settings.defaultSpeed.first()}")
            appendLine("skipSilence=${settings.skipSilence.first()}")
            appendLine("volumeBoost=${settings.volumeBoost.first()}")
            appendLine("skipBackSeconds=${settings.skipBackSeconds.first()}")
            appendLine("skipForwardSeconds=${settings.skipForwardSeconds.first()}")
            appendLine()

            appendLine("Subscriptions (${shows.size}):")
            if (shows.isEmpty()) {
                appendLine("(none)")
            } else {
                shows.forEach { show ->
                    appendLine("- ${show.title}")
                    appendLine("  feedUrl=${show.feedUrl}")
                    appendLine("  lastResult=${show.lastResult ?: "-"}")
                    appendLine("  lastFetchedAt=${formatTime(show.lastFetchedAt)}")
                    appendLine("  errorMessage=${show.errorMessage ?: "-"}")
                }
            }
            appendLine()

            appendLine("Failed downloads (${failedDownloads.size}):")
            if (failedDownloads.isEmpty()) {
                appendLine("(none)")
            } else {
                failedDownloads.forEach { item ->
                    val episode = item.episode
                    appendLine("- ${episode.title} (${item.podcastTitle})")
                    appendLine("  episodeId=${episode.id}")
                    appendLine("  audioUrl=${episode.audioUrl}")
                    appendLine("  error=${episode.downloadError ?: "-"}")
                }
            }
            appendLine()

            appendLine("Queue (${queueEntries.size}):")
            if (queueEntries.isEmpty()) {
                appendLine("(none)")
            } else {
                queueEntries.forEach { entry ->
                    appendLine("- ${entry.position}: ${entry.podcastTitle} — ${entry.episodeTitle} (${entry.episodeId})")
                }
            }
            appendLine()

            appendLine("Event log:")
            appendLine(log.read().ifBlank { "(no events recorded)" })
        }
        // A final boundary pass also covers legacy on-disk events and exception
        // messages supplied by other DiagnosticLog implementations.
        return DiagnosticSanitizer.sanitize(report)
    }

    private fun formatTime(epochMillis: Long?): String =
        epochMillis?.let { Instant.ofEpochMilli(it).toString() } ?: "-"

    private data class AppInfo(
        val versionName: String,
        val versionCode: String,
        val debuggable: Boolean,
    )

    private fun appInfo(): AppInfo {
        val packageInfo = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
        val versionCode = when {
            packageInfo == null -> "?"
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.P -> packageInfo.longVersionCode.toString()
            else -> @Suppress("DEPRECATION") packageInfo.versionCode.toString()
        }
        return AppInfo(
            versionName = packageInfo?.versionName ?: "?",
            versionCode = versionCode,
            debuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
        )
    }
}
