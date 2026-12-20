package com.crowleysimon.podcasts

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.playback.PlaybackConnection
import com.crowleysimon.podcasts.playback.PlaybackCoordinator
import com.crowleysimon.podcasts.playback.SleepTimerPreset
import com.crowleysimon.podcasts.playback.library.PodcastLibrary
import com.crowleysimon.podcasts.testing.PlaybackServiceRule
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.testMp3CodecConfig
import com.crowleysimon.podcasts.testing.writeSilenceWav
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class PlaybackSmokeTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val playbackRule = PlaybackServiceRule()

    @get:Rule(order = 2)
    val codecs = testMp3CodecConfig()

    @get:Rule(order = 3)
    val composeRule = createAndroidComposeRule<MainActivity>()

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
            val tone = writeSilenceWav(context, "smoke-tone.wav", seconds = 60)
            val podcastId = podcasts.addPodcast(
                SHOW_TITLE,
                "https://example.com/feed",
                null,
                null,
                null,
                null,
            )
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = EPISODE_ID,
                        podcastId = podcastId,
                        guid = EPISODE_ID,
                        title = EPISODE_TITLE,
                        descriptionHtml = null,
                        link = null,
                        audioUrl = "https://example.com/test.mp3",
                        audioLengthBytes = null,
                        audioMimeType = "audio/mpeg",
                        durationSeconds = 600,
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
                        downloadState = DownloadState.DOWNLOADED.name,
                        downloadPath = tone.absolutePath,
                        downloadedBytes = tone.length(),
                        downloadTotalBytes = tone.length(),
                        downloadError = null,
                        firstSeenAt = 1_000,
                        updatedAt = 1_000,
                    ),
                ),
            )
        }
        playbackRule.withController(connection) { controller ->
            controller.stop()
            controller.clearMediaItems()
        }
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                connection.state.value.currentEpisodeId == null
            },
        ) { "the playback timeline was not empty" }
    }

    @After
    fun tearDown() {
        playbackScope.cancel()
        playbackRule.releaseConnection(connection)
    }

    @Test
    fun playbackStartsAndTheCallKeyPauses() {
        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
            },
        ) { "the episode did not start playing" }

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_CALL) }
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) { !connection.state.value.isPlaying },
        ) { "the call key did not pause playback" }
    }

    @Test
    fun pausingWithinThirtySecondsOfTheEndMarksPlayed() {
        // A long media file with the resume point inside the last 30 s: the natural
        // end cannot arrive during the test, so the played flag can only come from
        // the Call-pause path (`markPlayedIfNearEnd`), not from STATE_ENDED.
        val wav = writeSilenceWav(context, "near-end-tone.wav", seconds = 60)
        runBlocking {
            val episode = database.podcastDao().getEpisode(EPISODE_ID)!!
            database.podcastDao().upsertEpisodes(
                listOf(
                    episode.copy(
                        durationSeconds = 60,
                        playbackPositionMs = 35_000,
                        played = false,
                        playedAt = null,
                        downloadState = DownloadState.DOWNLOADED.name,
                        downloadPath = wav.absolutePath,
                        downloadedBytes = wav.length(),
                        downloadTotalBytes = wav.length(),
                    ),
                ),
            )
        }
        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
            },
        ) { "the episode did not start playing" }

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_CALL) }
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) { !connection.state.value.isPlaying },
        ) { "the call key did not pause playback" }
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.played == true }
            },
        ) { "the episode was not marked played" }
    }

    @Test
    fun pausingFarFromTheEndDoesNotMarkPlayed() {
        runBlocking {
            val episode = database.podcastDao().getEpisode(EPISODE_ID)!!
            database.podcastDao().upsertEpisodes(
                listOf(
                    episode.copy(
                        durationSeconds = 600,
                        playbackPositionMs = 0,
                        played = false,
                        playedAt = null,
                    ),
                ),
            )
        }
        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                playbackRule.withController(connection) { it.isPlaying && it.currentPosition >= 500 } == true
            },
        ) { "playback did not pass the 500 ms mark" }

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_CALL) }
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) { !connection.state.value.isPlaying },
        ) { "the call key did not pause playback" }
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                runBlocking {
                    (database.podcastDao().getEpisode(EPISODE_ID)?.playbackPositionMs ?: 0) > 0
                }
            },
        ) { "the playback position was not persisted" }
        playbackRule.settle(100)

        assertFalse(runBlocking { database.podcastDao().getEpisode(EPISODE_ID)!!.played })
    }

    @Test
    fun sleepTimerCommandRoundTrips() {
        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == EPISODE_ID
            },
        ) { "the episode did not start playing" }

        playbackScope.launch { coordinator.setSleepTimer(SleepTimerPreset.FIFTEEN) }
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                connection.state.value.sleepTimerRemainingMs != null
            },
        ) { "the sleep timer did not round-trip" }
    }

    @Test
    fun miniPlayerIsHiddenOnSearchWhilePlaying() {
        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == EPISODE_ID
            },
        ) { "the episode did not start playing" }

        // Positive control: Home shows the mini-player for this episode, so its
        // absence on Search below is a real screen difference rather than "the
        // host never renders in this harness".
        composeRule.waitUntilExactlyOneExists(hasTestTag("mini-player-row"), timeoutMillis = 5_000)

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_STAR) }
        composeRule.waitUntilExactlyOneExists(hasText("9 Search"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("9 Search").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Search: "), timeoutMillis = 5_000)

        composeRule.onNodeWithTag("mini-player-row").assertDoesNotExist()
        composeRule.onNodeWithText(EPISODE_TITLE).assertDoesNotExist()
    }

    @Test
    fun poundTogglesTheFullPlayerWhilePlaying() {
        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == EPISODE_ID
            },
        ) { "the episode did not start playing" }

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_POUND) }
        composeRule.waitUntilExactlyOneExists(hasText("Now Playing"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Now Playing").assertIsDisplayed()

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_POUND) }
        composeRule.waitUntilDoesNotExist(hasText("Now Playing"), timeoutMillis = 5_000)
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("Podcasts").assertIsDisplayed()
    }

    @Test
    fun stateRefreshesOnPlayerEventsWithoutTheTicker() {
        connection.startTicker { }
        try {
            playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
            check(
                playbackRule.pumpUntil(timeoutMs = 10_000) {
                    playbackRule.withController(connection) { it.isPlaying } == true
                },
            ) { "the episode did not start playing" }
            assertEquals(EPISODE_ID, connection.state.value.currentEpisodeId)
        } finally {
            connection.startTicker()
        }
    }

    private fun seedEpisode(id: String, audioUrl: String) {
        runBlocking {
            val template = database.podcastDao().getEpisode(EPISODE_ID)!!
            database.podcastDao().upsertEpisodes(
                listOf(
                    template.copy(
                        id = id,
                        guid = id,
                        title = id,
                        audioUrl = audioUrl,
                        downloadState = DownloadState.NONE.name,
                        downloadPath = null,
                        downloadedBytes = 0,
                        downloadTotalBytes = null,
                    ),
                ),
            )
        }
    }

    private fun selectEpisode(id: String, audioUrl: String?) {
        val builder = MediaItem.Builder().setMediaId(PodcastLibrary.episodeItemId(id))
        if (audioUrl != null) builder.setUri(audioUrl)
        playbackRule.withController(connection) { controller ->
            controller.setMediaItems(listOf(builder.build()), 0, C.TIME_UNSET)
        }
    }

    @Test
    fun carSelectingAnHttpEpisodeDoesNotQueueOrPlayIt() {
        seedEpisode(HTTP_EPISODE_ID, "http://example.com/http.mp3")

        selectEpisode(HTTP_EPISODE_ID, "http://example.com/http.mp3")
        playbackRule.settle()

        assertFalse(connection.state.value.isPlaying)
        assertEquals(0, runBlocking { database.podcastDao().queueCountForEpisode(HTTP_EPISODE_ID) })
    }

    @Test
    fun carAddingAnHttpEpisodeDoesNotQueueOrPlayIt() {
        seedEpisode(HTTP_EPISODE_ID, "http://example.com/http.mp3")

        playbackRule.withController(connection) { controller ->
            controller.addMediaItem(
                MediaItem.Builder()
                    .setMediaId(PodcastLibrary.episodeItemId(HTTP_EPISODE_ID))
                    .setUri("http://example.com/http.mp3")
                    .build(),
            )
        }
        playbackRule.settle()

        assertFalse(connection.state.value.isPlaying)
        assertEquals(0, runBlocking { database.podcastDao().queueCountForEpisode(HTTP_EPISODE_ID) })
    }

    @Test
    fun carSelectingAMissingEpisodeDoesNotCrashOrQueueIt() {
        selectEpisode(MISSING_EPISODE_ID, "https://example.com/missing.mp3")
        playbackRule.settle()

        assertEquals(0, runBlocking { database.podcastDao().queueCountForEpisode(MISSING_EPISODE_ID) })

        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
            },
        ) { "the episode did not start playing" }
    }

    @Test
    fun carSelectingAnEpisodeWithoutAStartIndexStartsAndQueuesIt() {
        playbackRule.withController(connection) { controller ->
            controller.setMediaItem(
                MediaItem.Builder()
                    .setMediaId(PodcastLibrary.episodeItemId(EPISODE_ID))
                    .setUri("https://example.com/test.mp3")
                    .build(),
            )
        }
        playbackRule.pumpUntil(timeoutMs = 15_000) {
            connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
        }

        assertEquals(1, runBlocking { database.podcastDao().queueCountForEpisode(EPISODE_ID) })
    }

    @Test
    fun carSelectingANonEpisodeItemDoesNotPlayOrQueue() {
        playbackRule.withController(connection) { controller ->
            controller.setMediaItem(
                MediaItem.Builder()
                    .setMediaId(PodcastLibrary.podcastItemId("not-an-episode"))
                    .build(),
            )
        }
        playbackRule.settle()

        assertFalse(connection.state.value.isPlaying)
        assertEquals(0, runBlocking { database.podcastDao().queueCountForEpisode(EPISODE_ID) })
    }

    @Test
    fun carSelectingAnHttpEpisodeLeavesTheCurrentTimelineUntouched() {
        seedEpisode(HTTP_EPISODE_ID, "http://example.com/http.mp3")

        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        playbackRule.pumpUntil(timeoutMs = 15_000) {
            connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
        }
        val before = mediaIds()

        selectEpisode(HTTP_EPISODE_ID, "http://example.com/http.mp3")
        playbackRule.pumpUntil(timeoutMs = 5_000) {
            mediaIds() == before && connection.state.value.isPlaying
        }

        assertEquals(before, mediaIds())
        assertEquals(EPISODE_ID, connection.state.value.currentEpisodeId)
        assertTrue(connection.state.value.isPlaying)
    }

    @Test
    fun carSelectingAMissingEpisodeLeavesTheCurrentTimelineUntouched() {
        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        playbackRule.pumpUntil(timeoutMs = 15_000) {
            connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
        }
        val before = mediaIds()

        selectEpisode(MISSING_EPISODE_ID, "https://example.com/missing.mp3")
        playbackRule.pumpUntil(timeoutMs = 5_000) { mediaIds() == before }

        assertEquals(before, mediaIds())
        assertEquals(EPISODE_ID, connection.state.value.currentEpisodeId)
    }

    @Test
    fun carSelectingAValidEpisodePlaysWithAPlayableTimeline() {
        selectEpisode(EPISODE_ID, "https://example.com/test.mp3")
        playbackRule.pumpUntil(timeoutMs = 15_000) {
            connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
        }
        playbackRule.pumpUntil(timeoutMs = 5_000) {
            mediaIds() == listOf(EPISODE_ID) &&
                runBlocking { database.podcastDao().queueCountForEpisode(EPISODE_ID) } == 1
        }

        assertEquals(1, runBlocking { database.podcastDao().queueCountForEpisode(EPISODE_ID) })
    }

    @Test
    fun carAddingAValidEpisodeWithAnHttpTailSkipsTheTail() {
        seedEpisode(HTTP_EPISODE_ID, "http://example.com/http.mp3")

        playbackRule.withController(connection) { controller ->
            controller.addMediaItems(
                listOf(
                    MediaItem.Builder()
                        .setMediaId(PodcastLibrary.episodeItemId(EPISODE_ID))
                        .setUri("https://example.com/test.mp3")
                        .build(),
                    MediaItem.Builder()
                        .setMediaId(PodcastLibrary.episodeItemId(HTTP_EPISODE_ID))
                        .setUri("http://example.com/http.mp3")
                        .build(),
                ),
            )
        }
        playbackRule.pumpUntil(timeoutMs = 15_000) {
            connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
        }
        playbackRule.pumpUntil(timeoutMs = 5_000) {
            !mediaIds().contains(PodcastLibrary.episodeItemId(HTTP_EPISODE_ID))
        }

        assertEquals(0, runBlocking { database.podcastDao().queueCountForEpisode(HTTP_EPISODE_ID) })
        assertFalse(mediaIds().contains(PodcastLibrary.episodeItemId(HTTP_EPISODE_ID)))
    }

    @Test
    fun carAddingAValidEpisodeWithAMissingTailSkipsTheTail() {
        playbackRule.withController(connection) { controller ->
            controller.addMediaItems(
                listOf(
                    MediaItem.Builder()
                        .setMediaId(PodcastLibrary.episodeItemId(EPISODE_ID))
                        .setUri("https://example.com/test.mp3")
                        .build(),
                    MediaItem.Builder()
                        .setMediaId(PodcastLibrary.episodeItemId(MISSING_EPISODE_ID))
                        .setUri("https://example.com/missing.mp3")
                        .build(),
                ),
            )
        }
        playbackRule.pumpUntil(timeoutMs = 15_000) {
            connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
        }
        playbackRule.pumpUntil(timeoutMs = 5_000) {
            !mediaIds().contains(PodcastLibrary.episodeItemId(MISSING_EPISODE_ID))
        }

        assertEquals(0, runBlocking { database.podcastDao().queueCountForEpisode(MISSING_EPISODE_ID) })
        assertEquals(1, runBlocking { database.podcastDao().queueCountForEpisode(EPISODE_ID) })
    }

    @Test
    fun carAddingAnHttpEpisodeLeavesTheCurrentTimelineUntouched() {
        seedEpisode(HTTP_EPISODE_ID, "http://example.com/http.mp3")

        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        playbackRule.pumpUntil(timeoutMs = 15_000) {
            connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
        }
        playbackRule.pumpUntil(timeoutMs = 5_000) { mediaIds().isNotEmpty() }
        val before = mediaIds()

        playbackRule.withController(connection) { controller ->
            controller.addMediaItem(
                MediaItem.Builder()
                    .setMediaId(PodcastLibrary.episodeItemId(HTTP_EPISODE_ID))
                    .setUri("http://example.com/http.mp3")
                    .build(),
            )
        }
        playbackRule.pumpUntil(timeoutMs = 5_000) { mediaIds() == before }

        assertEquals(before, mediaIds())
        assertEquals(0, runBlocking { database.podcastDao().queueCountForEpisode(HTTP_EPISODE_ID) })
    }

    @Test
    fun carReselectingTheCurrentEpisodeKeepsPositionAndTheQueueTail() {
        seedLongEpisode(TAIL_EPISODE_ID, "https://example.com/tail.mp3")
        val wav = writeSilenceWav(context, "reselect-tone.wav", seconds = 60)
        runBlocking {
            val episode = database.podcastDao().getEpisode(EPISODE_ID)!!
            database.podcastDao().upsertEpisodes(
                listOf(
                    episode.copy(
                        durationSeconds = 600,
                        playbackPositionMs = 30_000,
                        downloadState = DownloadState.DOWNLOADED.name,
                        downloadPath = wav.absolutePath,
                        downloadedBytes = wav.length(),
                        downloadTotalBytes = wav.length(),
                    ),
                ),
            )
        }
        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        playbackRule.pumpUntil(timeoutMs = 15_000) {
            connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
        }
        runBlocking { coordinator.addToQueue(TAIL_EPISODE_ID) }
        playbackRule.pumpUntil(timeoutMs = 5_000) { queuedIds() == listOf(EPISODE_ID, TAIL_EPISODE_ID) }
        playbackRule.pumpUntil(timeoutMs = 5_000) {
            timelineEpisodeIds() == listOf(EPISODE_ID, TAIL_EPISODE_ID)
        }
        playbackRule.withController(connection) { controller -> controller.pause() }
        playbackRule.pumpUntil(timeoutMs = 5_000) { !connection.state.value.isPlaying }
        playbackRule.pumpUntil(timeoutMs = 5_000) {
            runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.lastPlayedAt != null }
        }

        selectEpisode(EPISODE_ID, "https://example.com/test.mp3")
        playbackRule.pumpUntil(timeoutMs = 10_000) {
            mediaIds() == listOf(EPISODE_ID, TAIL_EPISODE_ID)
        }
        // Wait for the resume seek to land (playback leaving zero), then assert it
        // resumed near the saved position rather than restarting from the beginning.
        playbackRule.pumpUntil(timeoutMs = 15_000) { currentPositionMs() >= 25_000 }

        assertTrue("position=${currentPositionMs()}", currentPositionMs() >= 25_000)
        assertEquals(listOf(EPISODE_ID, TAIL_EPISODE_ID), mediaIds())
    }

    @Test
    fun carAddingAnAlreadyQueuedEpisodeDoesNotDuplicateIt() {
        seedLongEpisode(TAIL_EPISODE_ID, "https://example.com/tail.mp3")
        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        playbackRule.pumpUntil(timeoutMs = 15_000) {
            connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
        }
        runBlocking { coordinator.addToQueue(TAIL_EPISODE_ID) }
        playbackRule.pumpUntil(timeoutMs = 5_000) { queuedIds() == listOf(EPISODE_ID, TAIL_EPISODE_ID) }
        playbackRule.pumpUntil(timeoutMs = 5_000) {
            timelineEpisodeIds() == listOf(EPISODE_ID, TAIL_EPISODE_ID)
        }

        addMediaItems(EPISODE_ID, TAIL_EPISODE_ID)
        // Wait for the add to settle; a persistent duplicate never satisfies this.
        playbackRule.pumpUntil(timeoutMs = 5_000) {
            timelineEpisodeIds().count { it == TAIL_EPISODE_ID } == 1 &&
                queuedIds().count { it == TAIL_EPISODE_ID } == 1
        }

        assertEquals(1, timelineEpisodeIds().count { it == TAIL_EPISODE_ID })
        assertEquals(1, queuedIds().count { it == TAIL_EPISODE_ID })
    }

    @Test
    fun carAddingANewTailQueuesItExactlyOnce() {
        seedLongEpisode(TAIL_EPISODE_ID, "https://example.com/tail.mp3")
        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        playbackRule.pumpUntil(timeoutMs = 15_000) {
            connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
        }

        addMediaItems(EPISODE_ID, TAIL_EPISODE_ID)
        playbackRule.pumpUntil(timeoutMs = 5_000) {
            queuedIds().count { it == TAIL_EPISODE_ID } == 1
        }
        playbackRule.pumpUntil(timeoutMs = 5_000) {
            timelineEpisodeIds() == listOf(EPISODE_ID, TAIL_EPISODE_ID)
        }

        assertEquals(1, queuedIds().count { it == TAIL_EPISODE_ID })
    }

    @Test
    fun carAddingTheCurrentEpisodeDoesNotDuplicateIt() {
        val wav = writeSilenceWav(context, "current-episode-tone.wav", seconds = 60)
        runBlocking {
            val episode = database.podcastDao().getEpisode(EPISODE_ID)!!
            database.podcastDao().upsertEpisodes(
                listOf(
                    episode.copy(
                        durationSeconds = 600,
                        downloadState = DownloadState.DOWNLOADED.name,
                        downloadPath = wav.absolutePath,
                        downloadedBytes = wav.length(),
                        downloadTotalBytes = wav.length(),
                    ),
                ),
            )
        }
        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        playbackRule.pumpUntil(timeoutMs = 15_000) {
            connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
        }
        playbackRule.pumpUntil(timeoutMs = 5_000) { queuedIds() == listOf(EPISODE_ID) }
        playbackRule.withController(connection) { controller -> controller.pause() }
        playbackRule.pumpUntil(timeoutMs = 5_000) { !connection.state.value.isPlaying }
        playbackRule.pumpUntil(timeoutMs = 5_000) {
            runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.lastPlayedAt != null }
        }

        addMediaItems(EPISODE_ID)
        playbackRule.pumpUntil(timeoutMs = 5_000) {
            connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
        }

        assertEquals(1, timelineEpisodeIds().count { it == EPISODE_ID })
        assertEquals(1, queuedIds().count { it == EPISODE_ID })
    }

    @Test
    fun carAddingANewEpisodeAcceptsItExactlyOnce() {
        seedLongEpisode(TAIL_EPISODE_ID, "https://example.com/tail.mp3")
        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        playbackRule.pumpUntil(timeoutMs = 15_000) {
            connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
        }
        check(playbackRule.pumpUntil(timeoutMs = 15_000) { queuedIds() == listOf(EPISODE_ID) }) {
            "initial episode was not queued"
        }

        addMediaItems(TAIL_EPISODE_ID)
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                queuedIds().count { it == TAIL_EPISODE_ID } == 1
            },
        ) { "tail episode was not queued" }
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                val ids = timelineEpisodeIds()
                ids.size == 2 && ids.toSet() == setOf(EPISODE_ID, TAIL_EPISODE_ID)
            },
        ) { "tail episode did not appear in timeline: ${timelineEpisodeIds()}" }

        assertEquals(1, timelineEpisodeIds().count { it == TAIL_EPISODE_ID })
        assertEquals(1, queuedIds().count { it == TAIL_EPISODE_ID })
    }

    @Test
    fun introSkipStartsPastTheConfiguredIntro() {
        val wav = writeSilenceWav(context, "intro-skip-tone.wav", seconds = 30)
        runBlocking {
            val episode = database.podcastDao().getEpisode(EPISODE_ID)!!
            val podcast = database.podcastDao().getPodcast(episode.podcastId)!!
            database.podcastDao().upsertPodcast(podcast.copy(skipFirstMs = 5_000))
            database.podcastDao().upsertEpisodes(
                listOf(
                    episode.copy(
                        durationSeconds = 30,
                        playbackPositionMs = 0,
                        played = false,
                        playedAt = null,
                        downloadState = DownloadState.DOWNLOADED.name,
                        downloadPath = wav.absolutePath,
                        downloadedBytes = wav.length(),
                        downloadTotalBytes = wav.length(),
                    ),
                ),
            )
        }

        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == EPISODE_ID && connection.state.value.isPlaying
            },
        ) { "the episode did not start playing" }
        check(
            playbackRule.pumpUntil(timeoutMs = 3_000) { currentPositionMs() >= 5_000 },
        ) { "the intro was not skipped" }
    }

    @Test
    fun outroSkipMarksTheEpisodePlayedAndStopsAtTheOutro() {
        val wav = writeSilenceWav(context, "outro-skip-tone.wav", seconds = 10)
        runBlocking {
            val episode = database.podcastDao().getEpisode(EPISODE_ID)!!
            val podcast = database.podcastDao().getPodcast(episode.podcastId)!!
            database.podcastDao().upsertPodcast(podcast.copy(skipFirstMs = 0, skipLastMs = 8_000))
            database.podcastDao().upsertEpisodes(
                listOf(
                    episode.copy(
                        durationSeconds = 10,
                        playbackPositionMs = 0,
                        played = false,
                        playedAt = null,
                        downloadState = DownloadState.DOWNLOADED.name,
                        downloadPath = wav.absolutePath,
                        downloadedBytes = wav.length(),
                        downloadTotalBytes = wav.length(),
                    ),
                ),
            )
        }

        playbackScope.launch { coordinator.playEpisode(EPISODE_ID) }
        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                runBlocking { database.podcastDao().getEpisode(EPISODE_ID)?.played == true }
            },
        ) { "the outro did not mark the episode played" }
        playbackRule.pumpUntil(timeoutMs = 5_000) { !connection.state.value.isPlaying }
        assertFalse(connection.state.value.isPlaying)
    }

    private fun useLongTransportMedia() {
        val wav = writeSilenceWav(context, "transport-tone.wav", seconds = 60)
        runBlocking {
            val episode = database.podcastDao().getEpisode(EPISODE_ID)!!
            database.podcastDao().upsertEpisodes(
                listOf(
                    episode.copy(
                        durationSeconds = 60,
                        downloadState = DownloadState.DOWNLOADED.name,
                        downloadPath = wav.absolutePath,
                        downloadedBytes = wav.length(),
                        downloadTotalBytes = wav.length(),
                    ),
                ),
            )
        }
    }

    @Test
    fun tappingSkipBackSeeksBack() {
        useLongTransportMedia()
        loadPausedEpisodeAt(20_000)

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_POUND) }
        composeRule.waitUntilExactlyOneExists(hasTestTag("transport-back"), timeoutMillis = 5_000)
        composeRule.onNodeWithTag("transport-back").performClick()

        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                playbackRule.withController(connection) { it.currentPosition < 15_000 } == true
            },
        ) { "the skip-back tap did not seek back" }
    }

    @Test
    fun tappingSkipForwardSeeksForward() {
        useLongTransportMedia()
        loadPausedEpisodeAt(5_000)

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_POUND) }
        composeRule.waitUntilExactlyOneExists(hasTestTag("transport-forward"), timeoutMillis = 5_000)
        composeRule.onNodeWithTag("transport-forward").performClick()

        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) {
                playbackRule.withController(connection) { it.currentPosition >= 30_000 } == true
            },
        ) { "the skip-forward tap did not seek forward" }
    }

    @Test
    fun tappingTheTransportCentreTogglesPlayback() {
        useLongTransportMedia()
        loadPausedEpisodeAt(1_000)

        composeRule.runOnUiThread { composeRule.activity.dispatchKey(KeyEvent.KEYCODE_POUND) }
        composeRule.waitUntilExactlyOneExists(hasTestTag("transport-toggle"), timeoutMillis = 5_000)
        composeRule.onNodeWithTag("transport-toggle").performClick()

        check(
            playbackRule.pumpUntil(timeoutMs = 5_000) { connection.state.value.isPlaying },
        ) { "the centre tap did not toggle playback" }
    }

    private fun loadPausedEpisodeAt(positionMs: Long) {
        runBlocking {
            val episode = database.podcastDao().getEpisode(EPISODE_ID)!!
            database.podcastDao().upsertEpisodes(listOf(episode.copy(playbackPositionMs = positionMs)))
        }
        runBlocking { coordinator.addToQueue(EPISODE_ID) }
        check(
            playbackRule.pumpUntil(timeoutMs = 15_000) {
                connection.state.value.currentEpisodeId == EPISODE_ID &&
                    !connection.state.value.isPlaying &&
                    (playbackRule.withController(connection) { it.currentPosition } ?: 0) in
                    (positionMs - 1_000)..(positionMs + 1_000)
            },
        ) { "the episode was not paused at $positionMs ms" }
    }

    private fun addMediaItems(vararg episodeIds: String) {
        playbackRule.withController(connection) { controller ->
            controller.addMediaItems(
                episodeIds.map { episodeMediaItem(it, "https://example.com/$it.mp3") },
            )
        }
    }

    private fun queuedIds(): List<String> =
        runBlocking { queue.queueEntries().map { it.episodeId } }

    private fun seedLongEpisode(id: String, audioUrl: String) {
        seedEpisode(id, audioUrl)
        runBlocking {
            val episode = database.podcastDao().getEpisode(id)!!
            database.podcastDao().upsertEpisodes(listOf(episode.copy(durationSeconds = 600)))
        }
    }

    private fun episodeMediaItem(episodeId: String, audioUrl: String): MediaItem =
        MediaItem.Builder()
            .setMediaId(PodcastLibrary.episodeItemId(episodeId))
            .setUri(audioUrl)
            .build()

    private fun mediaIds(): List<String> = playbackRule.withController(connection) { controller ->
        (0 until controller.mediaItemCount).map { index ->
            controller.getMediaItemAt(index).mediaId
        }
    } ?: emptyList()

    private fun timelineEpisodeIds(): List<String> = playbackRule.withController(connection) { controller ->
        (0 until controller.mediaItemCount).mapNotNull { index ->
            val mediaId = controller.getMediaItemAt(index).mediaId
            PodcastLibrary.episodeIdFromItemId(mediaId) ?: mediaId
        }
    } ?: emptyList()

    private fun currentPositionMs(): Long = playbackRule.withController(connection) { it.currentPosition } ?: 0

    private companion object {
        const val EPISODE_ID = "playback-smoke-episode"
        const val EPISODE_TITLE = "Playback episode"
        const val SHOW_TITLE = "Playback Show"
        const val HTTP_EPISODE_ID = "playback-smoke-http-episode"
        const val MISSING_EPISODE_ID = "playback-smoke-missing-episode"
        const val TAIL_EPISODE_ID = "playback-smoke-tail-episode"
    }
}
