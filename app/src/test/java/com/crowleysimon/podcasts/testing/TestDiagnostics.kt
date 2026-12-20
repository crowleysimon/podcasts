package com.crowleysimon.podcasts.testing

import android.content.Context
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.crowleysimon.podcasts.diagnostics.DiagnosticsExporter
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.settings.SettingsStore
import java.time.Clock
import kotlinx.coroutines.CoroutineScope

/** Real [DiagnosticsExporter] wired to the caller's in-memory test dependencies. */
fun testDiagnosticsExporter(
    context: Context,
    database: PodcastsDatabase,
    settings: SettingsStore,
    clock: Clock,
    scope: CoroutineScope,
    log: DiagnosticLog = DiagnosticLog.NoOp,
): DiagnosticsExporter = DiagnosticsExporter(
    context = context,
    log = log,
    podcasts = PodcastRepository(database.podcastDao(), clock),
    downloads = DownloadRepository(database.podcastDao(), clock, context),
    settings = settings,
    queue = QueueRepository(database.podcastDao(), clock),
    connection = PlaybackConnection(context, scope),
    clock = clock,
)
