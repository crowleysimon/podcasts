package com.crowleysimon.podcasts

import android.content.Context
import android.content.Intent
import androidx.media3.session.MediaBrowser
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.data.QueueRepository
import com.crowleysimon.podcasts.playback.PlaybackService
import com.crowleysimon.podcasts.playback.library.PodcastLibrary
import com.crowleysimon.podcasts.testing.PlaybackServiceRule
import com.crowleysimon.podcasts.testing.writeTestTone
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34])
class MediaBrowserTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val playbackRule = PlaybackServiceRule()

    @Inject lateinit var podcasts: PodcastRepository
    @Inject lateinit var database: PodcastsDatabase
    @Inject lateinit var queue: QueueRepository

    private lateinit var browser: MediaBrowser
    private lateinit var showItemId: String

    @Before
    fun setUp() {
        hiltRule.inject()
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
            showItemId = PodcastLibrary.podcastItemId(podcastId)
            val context = ApplicationProvider.getApplicationContext<Context>()
            val tone = writeTestTone(context)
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
                        durationSeconds = 3,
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
        browser = playbackRule.connectBrowser()
    }

    @Test
    fun rootExposesTheFourCarTabs() {
        val root = playbackRule.await(browser.getLibraryRoot(null))
        assertEquals(PodcastLibrary.ROOT_ID, root.value?.mediaId)

        val children = playbackRule.await(browser.getChildren(PodcastLibrary.ROOT_ID, 0, 50, null))
        assertEquals(
            listOf(
                PodcastLibrary.QUEUE_ID,
                PodcastLibrary.SHOWS_ID,
                PodcastLibrary.RECENT_ID,
                PodcastLibrary.DOWNLOADS_ID,
            ),
            children.value?.map { it.mediaId },
        )
    }

    @Test
    fun showsAndEpisodesBrowseThroughTheLibrary() {
        val shows = playbackRule.await(browser.getChildren(PodcastLibrary.SHOWS_ID, 0, 50, null))
        val showId = shows.value?.single()?.mediaId
        assertTrue(showId!!.startsWith("podcast:"))

        val episodes = playbackRule.await(browser.getChildren(showId, 0, 50, null))
        assertTrue(episodes.value?.single()?.mediaId!!.startsWith("episode:"))
    }

    @Test
    fun searchFindsLocalEpisodes() {
        playbackRule.await(browser.search("Astronomy", null))
        val results = playbackRule.await(browser.getSearchResult("Astronomy", 0, 50, null))

        assertTrue(results.value?.any { it.mediaId.startsWith("podcast:") } == true)
    }

    @Test
    fun playbackStartsFromALibraryEpisodeNode() {
        val episodes = playbackRule.await(browser.getChildren(showItemId, 0, 50, null))
        val episode = episodes.value!!.single()

        browser.setMediaItem(episode)
        browser.play()

        assertTrue(playbackRule.pumpUntil { browser.isPlaying })
        assertTrue(runBlocking { queue.isQueued(EPISODE_ID) })
    }

    @Test
    fun manifestDeclaresCarMediaSupport() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val mediaBrowserServices = context.packageManager.queryIntentServices(
            Intent("android.media.browse.MediaBrowserService").setPackage(context.packageName),
            0,
        )

        assertTrue(
            mediaBrowserServices.any { it.serviceInfo.name == PlaybackService::class.java.name },
        )

        val libraryServices = context.packageManager.queryIntentServices(
            Intent("androidx.media3.session.MediaLibraryService").setPackage(context.packageName),
            0,
        )
        assertTrue(
            "the Media3 library interface Android Auto discovers must be declared",
            libraryServices.any { it.serviceInfo.name == PlaybackService::class.java.name },
        )

        val info = context.packageManager.getApplicationInfo(
            context.packageName,
            android.content.pm.PackageManager.GET_META_DATA,
        )
        assertTrue(info.metaData?.containsKey("com.google.android.gms.car.application") == true)
        assertTrue(info.metaData?.containsKey("com.android.automotive") == true)
    }

    private companion object {
        const val SHOW_TITLE = "Astronomy Weekly"
        const val EPISODE_ID = "media-browser-episode"
        const val EPISODE_TITLE = "Astronomy episode"
    }
}
