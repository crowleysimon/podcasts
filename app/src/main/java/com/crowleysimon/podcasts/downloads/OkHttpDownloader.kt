package com.crowleysimon.podcasts.downloads

import android.content.Context
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.di.TransferClient
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

@Singleton
class OkHttpDownloader @Inject constructor(
    @TransferClient private val client: OkHttpClient,
    @ApplicationContext private val context: Context,
    private val clock: Clock,
    private val log: DiagnosticLog = DiagnosticLog.NoOp,
) : Downloader {
    override suspend fun download(
        episode: EpisodeEntity,
        onProgress: suspend (downloaded: Long, total: Long?) -> Unit,
    ): DownloadResult = withContext(Dispatchers.IO) {
        val directory = File(context.filesDir, "downloads/${episode.podcastId}")
        if (!directory.exists() && !directory.mkdirs()) {
            return@withContext DownloadResult.Failure("Could not create download directory", retryable = true)
        }
        val extension = extensionFor(episode)
        val target = File(directory, "${episode.id}.$extension")
        val part = File(directory, "${episode.id}.$extension.part")
        part.delete()
        try {
            val request = Request.Builder()
                .url(episode.audioUrl)
                .header("Accept", ACCEPT)
                .build()
            val call = client.newCall(request)
            // Cancelling the coroutine also interrupts an in-flight body read, not just
            // the suspending progress callbacks between reads.
            val cancellationHandle = currentCoroutineContext().job.invokeOnCompletion {
                call.cancel()
            }
            try {
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        log.warn("download", "GET ${episode.audioUrl} -> HTTP ${response.code}")
                        return@withContext DownloadResult.Failure(
                            message = "HTTP ${response.code}",
                            retryable = response.code == 429 || response.code >= 500,
                        )
                    }
                    val body = response.body
                    if (!isAudioResponse(episode.audioUrl, body.contentType()?.toString())) {
                        log.warn(
                            "download",
                            "GET ${episode.audioUrl} returned non-audio content type ${body.contentType()}",
                        )
                        return@withContext DownloadResult.Failure("Not an audio file", retryable = false)
                    }
                    val total = body.contentLength().takeIf { it >= 0 }
                    var downloaded = 0L
                    var lastReportedBytes = 0L
                    var lastReportedAt = 0L
                    body.byteStream().use { input ->
                        part.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val read = input.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                                downloaded += read
                                val now = clock.millis()
                                if (downloaded - lastReportedBytes >= PROGRESS_BYTES ||
                                    now - lastReportedAt >= PROGRESS_MS
                                ) {
                                    lastReportedBytes = downloaded
                                    lastReportedAt = now
                                    onProgress(downloaded, total)
                                }
                            }
                        }
                    }
                    if (total != null && downloaded != total) {
                        part.delete()
                        log.warn(
                            "download",
                            "Incomplete download for ${episode.id} ($downloaded/$total bytes from ${episode.audioUrl})",
                        )
                        return@withContext DownloadResult.Failure(
                            "Incomplete download ($downloaded/$total)",
                            retryable = true,
                        )
                    }
                    target.delete()
                    if (!part.renameTo(target)) {
                        part.delete()
                        log.warn("download", "Could not finalise download for ${episode.id}")
                        return@withContext DownloadResult.Failure("Could not finalise download", retryable = true)
                    }
                    DownloadResult.Success(path = target.absolutePath, bytes = downloaded)
                }
            } finally {
                cancellationHandle.dispose()
            }
        } catch (cancellation: CancellationException) {
            part.delete()
            throw cancellation
        } catch (throwable: Throwable) {
            part.delete()
            currentCoroutineContext().ensureActive()
            log.error(
                "download",
                "Download failed for episode ${episode.id} (${episode.audioUrl})",
                throwable,
            )
            DownloadResult.Failure(
                message = throwable.message ?: throwable::class.java.simpleName,
                retryable = true,
            )
        }
    }

    private fun extensionFor(episode: EpisodeEntity): String {
        val fromUrl = episode.audioUrl.substringBefore('?').substringAfterLast('.', "").lowercase()
        if (fromUrl in AUDIO_EXTENSIONS) return fromUrl
        return when (episode.audioMimeType?.lowercase()) {
            "audio/mpeg" -> "mp3"
            "audio/mp4", "audio/x-m4a", "audio/m4a" -> "m4a"
            "audio/aac" -> "aac"
            "audio/ogg" -> "ogg"
            else -> "mp3"
        }
    }

    private fun isAudioResponse(url: String, contentType: String?): Boolean {
        val type = contentType?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        if (type == "text/html" || type == "text/xml" || type == "application/xml") return false
        if (type.startsWith("audio/") || type.startsWith("video/") || type == "application/octet-stream") {
            return true
        }
        return url.substringBefore('?').substringAfterLast('.', "").lowercase() in AUDIO_EXTENSIONS
    }

    private companion object {
        const val ACCEPT = "audio/*, application/octet-stream, */*"
        const val PROGRESS_BYTES = 512L * 1024
        const val PROGRESS_MS = 1_000L
        val AUDIO_EXTENSIONS = setOf("mp3", "m4a", "aac", "ogg", "oga", "opus", "wav", "flac", "mp4", "m4b")
    }
}
