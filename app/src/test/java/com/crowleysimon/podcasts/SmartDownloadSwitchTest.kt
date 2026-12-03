package com.crowleysimon.podcasts

import android.content.Context
import androidx.media3.common.Player
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.playback.library.PodcastLibrary
import com.crowleysimon.podcasts.testing.PlaybackServiceRule
import com.crowleysimon.podcasts.testing.testMp3CodecConfig
import com.crowleysimon.podcasts.testing.writeTestTone
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The service only treats https audio URLs as playable, so a "streaming" episode
 * cannot be driven from a local file URI in a harness test. This covers the same
 * Room -> queue collector -> QueueSynchronizer wiring in the opposite, equally
 * required direction: losing the download switches the playing item back to the
 * stream. The download-completion direction is covered by QueueSynchronizerTest.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class SmartDownloadSwitchTest {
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
    lateinit var downloads: DownloadRepository

    @Before
    fun setUp() {
        hiltRule.inject()
    }

    @Test
    fun `losing the download switches the playing item back to the stream`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tone = writeTestTone(context)
        val podcastId = runBlocking {
            podcasts.addPodcast("Show", "https://example.com/feed", null, null, null, null)
        }
        runBlocking {
            database.podcastDao().upsertEpisodes(
                listOf(
                    EpisodeEntity(
                        id = "e1",
                        podcastId = podcastId,
                        guid = "e1",
                        title = "Episode e1",
                        descriptionHtml = null,
                        link = null,
                        audioUrl = "https://example.com/e1.mp3",
                        audioLengthBytes = null,
                        audioMimeType = "audio/mpeg",
                        durationSeconds = 30,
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

        val browser = playbackRule.connectBrowser()
        val item = playbackRule.await(browser.getItem(PodcastLibrary.episodeItemId("e1"))).value!!
        browser.setMediaItem(item)
        playbackRule.pumpUntil { browser.playbackState == Player.STATE_READY || browser.playerError != null }
        assertTrue(playbackRule.pumpUntil { browser.currentPosition >= 1_000 })

        runBlocking { downloads.reset("e1") }

        assertTrue(
            "playback should switch back to the stream uri",
            playbackRule.pumpUntil {
                browser.currentMediaItem?.localConfiguration?.uri.toString() == "https://example.com/e1.mp3"
            },
        )
    }
}
