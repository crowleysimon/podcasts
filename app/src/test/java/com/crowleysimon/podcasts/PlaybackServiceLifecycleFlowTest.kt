package com.crowleysimon.podcasts

import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.downloads.DownloadScheduler
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.SleepTimerPreset
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.FakeDownloadScheduler
import com.crowleysimon.podcasts.testing.PlaybackServiceRule
import com.crowleysimon.podcasts.testing.testMp3CodecConfig
import com.crowleysimon.podcasts.testing.writeSilenceWav
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The playback service's lifecycle and settings applications through the real
 * `MediaSessionService`: the queue-drop halves of the near-end and outro paths
 * (BG-22, BG-24), the `onTaskRemoved` stop condition (BG-31), the smart-download
 * loop (BG-38), the playback notification (BG-37), and the default speed for
 * episodes with no override (BG-45).
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class PlaybackServiceLifecycleFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val playbackRule = PlaybackServiceRule()

    @get:Rule(order = 2)
    val codecs = testMp3CodecConfig()

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var connection: PlaybackConnection

    @Inject
    lateinit var coordinator: PlaybackCoordinator

    @Inject
    lateinit var queue: QueueRepository

    @Inject
    lateinit var settings: SettingsStore

    @Inject
    lateinit var downloadScheduler: DownloadScheduler

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val playbackScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Before
    fun setUp() {
        hiltRule.inject()
        playbackRule.registerService()
        connection.connect()
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                playbackRule.withController(connection) { true } == true
            },
        ) { "the playback connection did not connect" }
        runBlocking {
            database.clearAllTables()
            val podcastId = podcasts.addPodcast(
                SHOW_TITLE,
                "https://example.com/feed",
                null,
                null,
                null,
                null,
            )
            val tone = writeSilenceWav(context, TONE_NAME, seconds = 60)
            database.podcastDao().upsertEpisodes(
                listOf(
                    episode(
                        id = EPISODE_ID,
                        title = EPISODE_TITLE,
                        podcastId = podcastId,
                        file = tone,
                        durationSeconds = 1_800L,
                    ),
                ),
            )
        }
        playbackRule.withController(connection) { controller ->
            controller.stop()
            controller.clearMediaItems()
        }
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) { connection.state.value.currentEpisodeId == null },
        ) { "the playback timeline was not empty" }
    }

    @After
    fun tearDown() {
        playbackScope.cancel()
        playbackRule.releaseConnection(connection)
    }

    private fun episode(
        id: String,
        title: String,
        podcastId: String,
        file: File?,
        durationSeconds: Long,
    ) = EpisodeEntity(
        id = id,
        podcastId = podcastId,
        guid = id,
        title = title,
        descriptionHtml = null,
        link = null,
        audioUrl = "https://example.com/$id.mp3",
        audioLengthBytes = null,
        audioMimeType = "audio/mpeg",
        durationSeconds = durationSeconds,
        publishedAt = 1_000,
        imageUrl = null,
        seasonNumber = null,
        episodeNumber = null,
        chaptersUrl = null,
        played = false,
        playedAt = null,
        playbackPositionMs = 0,
        lastPlayedAt = null,
        speedOverride = null,
        downloadState = if (file != null) DownloadState.DOWNLOADED.name else DownloadState.NONE.name,
        downloadPath = file?.absolutePath,
        downloadedBytes = file?.length() ?: 0L,
        downloadTotalBytes = file?.length(),
        downloadError = null,
        firstSeenAt = 1_000,
        updatedAt = 1_000,
    )

    private fun startPlaying() {
        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
            },
        ) { "the episode did not start playing; state=${connection.state.value}" }
    }

    private fun queuedIds(): List<String> = runBlocking { queue.queueEntries().map { it.episodeId } }

    private fun positionMs(): Long =
        playbackRule.withController(connection) { it.currentPosition } ?: 0L

    private fun currentEpisodeId(): String? =
        playbackRule.withController(connection) { it.currentMediaItem?.mediaId }

    private fun mediaIds(): List<String> = playbackRule.withController(connection) { controller ->
        (0 until controller.mediaItemCount).map { controller.getMediaItemAt(it).mediaId }
    } ?: emptyList()

    private fun stored(): EpisodeEntity? = runBlocking { database.podcastDao().getEpisode(EPISODE_ID) }

    // ------------------------------------- BG-22: near-end pause drops the queue

    @Test
    fun pausingNearTheEndMarksPlayedAndDropsTheQueueEntry() {
        runBlocking {
            val tone = writeSilenceWav(context, NEAR_END_TONE, seconds = 60)
            database.podcastDao().upsertEpisodes(
                listOf(
                    stored()!!.copy(
                        durationSeconds = 60,
                        playbackPositionMs = 35_000,
                        downloadState = DownloadState.DOWNLOADED.name,
                        downloadPath = tone.absolutePath,
                        downloadedBytes = tone.length(),
                        downloadTotalBytes = tone.length(),
                    ),
                ),
            )
        }
        startPlaying()
        assertTrue("the queue entry must exist before the pause", EPISODE_ID in queuedIds())

        playbackRule.withController(connection) { it.pause() }
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) { stored()?.played == true },
        ) { "the near-end pause did not mark the episode played" }
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { EPISODE_ID !in queuedIds() }) {
            "the played episode must be dropped from the queue; queue=${queuedIds()}"
        }
    }

    // --------------------------------------- BG-24: outro skip drops the queue

    @Test
    fun outroSkipMarksPlayedAndDropsTheQueueEntry() {
        runBlocking {
            val tone = writeSilenceWav(context, OUTRO_TONE, seconds = 10)
            val podcast = database.podcastDao().getPodcast(stored()!!.podcastId)!!
            database.podcastDao().upsertPodcast(podcast.copy(skipLastMs = 8_000))
            database.podcastDao().upsertEpisodes(
                listOf(
                    stored()!!.copy(
                        durationSeconds = 10,
                        playbackPositionMs = 0,
                        downloadState = DownloadState.DOWNLOADED.name,
                        downloadPath = tone.absolutePath,
                        downloadedBytes = tone.length(),
                        downloadTotalBytes = tone.length(),
                    ),
                ),
            )
        }
        startPlaying()
        assertTrue("the queue entry must exist before the outro", EPISODE_ID in queuedIds())

        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) { stored()?.played == true },
        ) { "the outro did not mark the episode played" }
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { !connection.state.value.isPlaying }) {
            "the outro did not stop playback"
        }
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { EPISODE_ID !in queuedIds() }) {
            "the outro-played episode must be dropped from the queue; queue=${queuedIds()}"
        }
    }

    // ------------------- End of episode outro pause holds the finished episode

    @Test
    fun endOfEpisodeOutroPauseStaysOnTheFinishedEpisode() {
        val finishedTone = writeSilenceWav(context, OUTRO_EOE_TONE, seconds = 20)
        val nextTone = writeSilenceWav(context, NEXT_TONE, seconds = 60)
        runBlocking {
            val finished = stored()!!
            val podcast = database.podcastDao().getPodcast(finished.podcastId)!!
            database.podcastDao().upsertPodcast(podcast.copy(skipLastMs = 15_000))
            database.podcastDao().upsertEpisodes(
                listOf(
                    finished.copy(
                        durationSeconds = 20L,
                        playbackPositionMs = 0,
                        played = false,
                        playedAt = null,
                        downloadState = DownloadState.DOWNLOADED.name,
                        downloadPath = finishedTone.absolutePath,
                        downloadedBytes = finishedTone.length(),
                        downloadTotalBytes = finishedTone.length(),
                    ),
                    episode(
                        id = NEXT_EPISODE_ID,
                        title = NEXT_EPISODE_TITLE,
                        podcastId = finished.podcastId,
                        file = nextTone,
                        durationSeconds = 60L,
                    ),
                ),
            )
            queue.enqueue(NEXT_EPISODE_ID)
        }
        playbackScope.launch { coordinator.setSleepTimer(SleepTimerPreset.END_OF_EPISODE) }
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { connection.state.value.sleepTimerEndOfEpisode }) {
            "the End of episode sleep timer was not applied"
        }

        startPlaying()
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                mediaIds() == listOf(EPISODE_ID, NEXT_EPISODE_ID)
            },
        ) { "the queue was not loaded as [finished, next], got ${mediaIds()}" }
        check(playbackRule.pumpUntil(timeoutMs = 10_000) { positionMs() > 1_000 }) {
            "playback never got going; state=${connection.state.value}"
        }

        check(
            playbackRule.pumpUntil(timeoutMs = 20_000) {
                !connection.state.value.isPlaying
            },
        ) { "the outro never paused playback; state=${connection.state.value}" }

        // A queue emission from the old pause path lands asynchronously; give it
        // time to advance before asserting where playback actually stopped.
        playbackRule.settle(1_000)

        assertEquals(
            "the End of episode pause must stay on the finished episode, not advance",
            EPISODE_ID,
            currentEpisodeId(),
        )
        assertNotEquals(
            "the next queue item must not become current",
            NEXT_EPISODE_ID,
            currentEpisodeId(),
        )
        assertFalse("the player must be paused at the outro", connection.state.value.isPlaying)
        assertTrue(
            "expected the pause at $OUTRO_PAUSE_MS ms, was ${positionMs()} ms",
            kotlin.math.abs(positionMs() - OUTRO_PAUSE_MS) <= POSITION_TOLERANCE_MS,
        )
    }

    // ------------------------------------- auto-advance resumes next episode

    @Test
    fun autoAdvanceResumesTheNextEpisodeFromItsSavedPosition() {
        val firstTone = writeSilenceWav(context, AUTO_ADVANCE_FIRST_TONE, seconds = 10)
        val nextTone = writeSilenceWav(context, AUTO_ADVANCE_NEXT_TONE, seconds = 60)
        runBlocking {
            val first = stored()!!
            database.podcastDao().upsertEpisodes(
                listOf(
                    first.copy(
                        durationSeconds = 10L,
                        playbackPositionMs = 0,
                        played = false,
                        playedAt = null,
                        downloadState = DownloadState.DOWNLOADED.name,
                        downloadPath = firstTone.absolutePath,
                        downloadedBytes = firstTone.length(),
                        downloadTotalBytes = firstTone.length(),
                    ),
                    episode(
                        id = RESUME_NEXT_EPISODE_ID,
                        title = RESUME_NEXT_EPISODE_TITLE,
                        podcastId = first.podcastId,
                        file = nextTone,
                        durationSeconds = 600L,
                    ).copy(playbackPositionMs = 50_000L),
                ),
            )
            queue.enqueue(RESUME_NEXT_EPISODE_ID)
        }
        startPlaying()
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                mediaIds() == listOf(EPISODE_ID, RESUME_NEXT_EPISODE_ID)
            },
        ) { "the queue was not loaded as [first, next], got ${mediaIds()}" }

        check(
            playbackRule.pumpUntil(timeoutMs = 3_000) {
                currentEpisodeId() == RESUME_NEXT_EPISODE_ID && positionMs() >= 45_000
            },
        ) {
            "auto-advance did not resume the next episode near 50 s; " +
                "current=${currentEpisodeId()} position=${positionMs()} state=${connection.state.value}"
        }
    }

    // ------------------------------------------- BG-31: onTaskRemoved stop rule

    @Test
    fun taskRemovalStopsAnIdleService() {
        playbackRule.onTaskRemoved()
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { playbackRule.isStoppedBySelf() }) {
            "an idle service must stop itself when the task is removed"
        }
    }

    @Test
    fun taskRemovalKeepsAPlayingServiceAlive() {
        startPlaying()

        playbackRule.onTaskRemoved()
        playbackRule.settle(300)

        assertFalse(
            "a playing service must not stop itself when the task is removed",
            playbackRule.isStoppedBySelf(),
        )
    }

    // ------------------------------------------------ BG-37: the notification

    @Test
    fun playbackPostsANotificationOnThePlaybackChannel() {
        startPlaying()

        val manager = context.getSystemService(NotificationManager::class.java)
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                shadowOf(manager).allNotifications.any { it.channelId == "playback" }
            },
        ) {
            "no notification was posted on the playback channel; posted=" +
                shadowOf(manager).allNotifications.map { it.channelId }
        }
    }

    // --------------------------------------------- BG-38: smart download loop

    @Test
    fun smartDownloadLoopEnqueuesTheQualifyingPlayingEpisode() {
        runBlocking { settings.setSmartDownload(true) }
        startPlaying()
        // Pause so the stream rebuild below cannot lose a live position; the
        // service's loop reads the player position, not isPlaying.
        playbackRule.withController(connection) { it.pause() }
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { !connection.state.value.isPlaying }) {
            "playback did not pause"
        }
        playbackRule.settle(100)
        playbackRule.withController(connection) { it.seekTo(45_000) }
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { positionMs() >= 30_000 }) {
            "the position never passed the smart-download threshold; pos=${positionMs()}"
        }

        // Smart download only fires for a streaming (not downloaded) episode, so
        // the playing item's stored state is flipped to NONE the way a deleted
        // download would leave it; the loop reads Room, not the file.
        runBlocking {
            database.podcastDao().upsertEpisodes(
                listOf(
                    stored()!!.copy(
                        downloadState = DownloadState.NONE.name,
                        downloadPath = null,
                        downloadedBytes = 0,
                        downloadTotalBytes = null,
                    ),
                ),
            )
        }
        playbackRule.settle(500)
        playbackRule.withController(connection) { it.seekTo(45_000) }
        check(playbackRule.pumpUntil(timeoutMs = 5_000) { positionMs() >= 30_000 }) {
            "the position was lost across the stream rebuild; pos=${positionMs()}"
        }

        val scheduler = downloadScheduler as FakeDownloadScheduler
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                scheduler.enqueued.contains(EPISODE_ID)
            },
        ) { "the smart-download loop never enqueued the episode; enqueued=${scheduler.enqueued}" }
        check(playbackRule.pumpUntil(timeoutMs = 10_000) {
            stored()?.downloadState == DownloadState.QUEUED.name
        }) { "the smart download was not recorded as QUEUED, got ${stored()?.downloadState}" }
    }

    // ------------------------------------------- SE-9: auto-cleanup at end

    @Test
    fun endOfEpisodeAutoCleanupResetsTheCompletedDownload() {
        val tone = writeSilenceWav(context, CLEANUP_TONE, seconds = 3)
        runBlocking {
            database.podcastDao().upsertEpisodes(
                listOf(
                    stored()!!.copy(
                        durationSeconds = 3,
                        playbackPositionMs = 0,
                        downloadState = DownloadState.DOWNLOADED.name,
                        downloadPath = tone.absolutePath,
                        downloadedBytes = tone.length(),
                        downloadTotalBytes = tone.length(),
                    ),
                ),
            )
        }

        startPlaying()
        check(playbackRule.pumpUntil(timeoutMs = 15_000) { stored()?.played == true }) {
            "the episode never reached its end"
        }
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                stored()?.downloadState == DownloadState.NONE.name
            },
        ) { "auto-cleanup did not reset the finished download, got ${stored()?.downloadState}" }
        assertFalse("the cleaned file must be gone from disk", tone.exists())
    }

    // ------------------------------------------------ BG-45: the default speed    @Test
    fun defaultSpeedAppliesToEpisodesWithoutAnOverrideAndFollowsChanges() {
        runBlocking { settings.setDefaultSpeed(1.5f) }
        startPlaying()

        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                kotlin.math.abs(connection.state.value.speed - 1.5f) < 0.01f
            },
        ) { "the default 1.5x speed was not applied; speed=${connection.state.value.speed}" }
        assertEquals(
            "the episode must keep no override when the default is used",
            null,
            stored()?.speedOverride,
        )

        runBlocking { settings.setDefaultSpeed(1.75f) }
        check(
            playbackRule.pumpUntil(timeoutMs = 10_000) {
                kotlin.math.abs(connection.state.value.speed - 1.75f) < 0.01f
            },
        ) { "a changed default speed did not follow on the player; speed=${connection.state.value.speed}" }
    }

    private companion object {
        const val SHOW_TITLE = "Lifecycle Show"
        const val EPISODE_ID = "lifecycle-episode"
        const val EPISODE_TITLE = "Lifecycle episode"
        const val TONE_NAME = "lifecycle-tone.wav"
        const val NEAR_END_TONE = "lifecycle-near-end.wav"
        const val OUTRO_TONE = "lifecycle-outro.wav"
        const val CLEANUP_TONE = "lifecycle-cleanup.wav"
        const val OUTRO_EOE_TONE = "lifecycle-outro-eoe.wav"
        const val NEXT_TONE = "lifecycle-outro-eoe-next.wav"
        const val NEXT_EPISODE_ID = "lifecycle-next-episode"
        const val NEXT_EPISODE_TITLE = "Lifecycle next episode"
        const val AUTO_ADVANCE_FIRST_TONE = "lifecycle-auto-advance-first.wav"
        const val AUTO_ADVANCE_NEXT_TONE = "lifecycle-auto-advance-next.wav"
        const val RESUME_NEXT_EPISODE_ID = "lifecycle-resume-next"
        const val RESUME_NEXT_EPISODE_TITLE = "Lifecycle resume next"
        const val OUTRO_PAUSE_MS = 5_000L
        const val POSITION_TOLERANCE_MS = 500L
    }
}
