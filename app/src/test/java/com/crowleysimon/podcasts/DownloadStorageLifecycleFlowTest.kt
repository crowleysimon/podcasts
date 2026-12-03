package com.crowleysimon.podcasts

import android.content.Context
import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import com.crowleysimon.podcasts.data.DownloadRepository
import com.crowleysimon.podcasts.data.DownloadState
import com.crowleysimon.podcasts.data.EpisodeEntity
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.settings.SettingsStore
import com.crowleysimon.podcasts.testing.dispatchKey
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Downloads are the one feature whose state is not in the database: an audio file on disk
 * and a row in Room have to agree, and almost every way they can disagree is triggered by
 * something the user does on a screen rather than by the download worker.
 *
 * The existing suite proves a downloaded row opens its episode and that the options screen
 * is reachable. It never opens the files, so nothing here was checking the half that a user
 * would actually notice: a "deleted" download that still occupies storage, a cap that is
 * only advisory, a half-written file deleted out from under an in-flight download, or an
 * unsubscribe that leaves the audio behind.
 *
 * Nothing is faked here either. [com.crowleysimon.podcasts.downloads.StorageManager],
 * [com.crowleysimon.podcasts.data.DownloadRepository] and the real ViewModels are the
 * production ones from the graph, and the files are real files under the activity's
 * `filesDir`, so every assertion below is about bytes on disk as well as rows in Room.
 */
@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class DownloadStorageLifecycleFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var downloads: DownloadRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var settings: SettingsStore

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private var podcastId: String = ""

    @Before
    fun setUp() {
        hiltRule.inject()
        downloadsRoot().deleteRecursively()
        runBlocking {
            database.clearAllTables()
            podcastId = podcasts.addPodcast(
                title = SHOW_TITLE,
                feedUrl = "https://example.com/feed",
                siteUrl = null,
                descriptionHtml = null,
                author = null,
                imageUrl = null,
            )
        }
    }

    // ------------------------------------------------------------- delete all

    @Test
    fun deletingAllDownloadsTakesTheFilesWithItAndEmptiesTheStorageSummary() {
        val played = downloaded("e1", "Episode one", played = true, bytes = 10)
        val unplayed = downloaded("e2", "Episode two", played = false, bytes = 20)
        openDownloads()

        press(KeyEvent.KEYCODE_STAR)
        composeRule.waitUntilExactlyOneExists(hasText("Downloads options"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("2 Delete all downloads", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("2 Delete all downloads", substring = true).performClick()

        // The dialog has to say what is being lost, because the files are the only copy of
        // these episodes — the feed will not serve them again.
        composeRule.waitUntilExactlyOneExists(
            hasText("Delete every downloaded audio file? They can be downloaded again."),
            timeoutMillis = 5_000,
        )
        runBlocking {
            assertEquals(2, downloads.downloadedEpisodes().size)
        }
        // Both the dialog title and its button say "Delete all"; only the one inside the
        // dialog is the action.
        composeRule.onNode(hasText("Delete all") and hasAnyAncestor(isDialog())).performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            // Room read of the downloaded set after the dialog's "Delete all"; the click does not pump.
            composeRule.waitForIdle()
            runBlocking { downloads.downloadedEpisodes().isEmpty() }
        }

        // The rows are gone from Room *and* the bytes are gone from the disk. Either alone
        // would leave the user with a library that lies about how much storage it uses.
        listOf(played, unplayed).forEach { file ->
            assertEquals(
                "the file behind $file should have been deleted",
                DownloadState.NONE.name,
                runBlocking { downloads.getEpisode(file.nameWithoutExtension)!!.downloadState },
            )
        }
        assertFalse("the played file should be gone, was $played", played.exists())
        assertFalse("the unplayed file should be gone, was $unplayed", unplayed.exists())
        assertFalse("the downloads folder itself should be empty", downloadsRoot().listFiles().orEmpty().any())

        // The user is told it happened, which is the only feedback this screen gives -- and
        // it is given on the Downloads screen, so the options screen has to be left before
        // there is anything to read.
        press(KeyEvent.KEYCODE_BACK)
        composeRule.waitUntilExactlyOneExists(hasText("All downloads deleted"), timeoutMillis = 5_000)
        // The summary is derived from the same Room query, so it can only read zero if the
        // rows really are gone.
        composeRule.waitUntilExactlyOneExists(
            hasText("Storage: 0 B of 2.0 GB"),
            timeoutMillis = 5_000,
        )
    }

    // ------------------------------------------------------------------- cap

    @Test
    fun openingDownloadsUnderAShrunkCapDropsTheOldestPlayedDownloadAndKeepsTheUnplayedOne() {
        // Two played downloads and one unplayed, so the cap has a choice to make: the
        // policy is "played first, oldest first", and the unplayed one must survive even
        // though dropping it would be simpler.
        val oldest = downloaded("e1", "Played oldest", played = true, bytes = 10, playedAt = 1_000)
        val newer = downloaded("e2", "Played newer", played = true, bytes = 10, playedAt = 2_000)
        val unplayed = downloaded("e3", "Still unplayed", played = false, bytes = 10)
        // 30 bytes of downloads against a 25 byte cap: one file has to go, and only one.
        runBlocking { settings.setStorageCapBytes(25) }

        openDownloads()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            // The cap eviction is triggered by opening Downloads (navigation/store), not a click, and it runs off the composition; only this pump lets it land.
            composeRule.waitForIdle()
            runBlocking { downloads.getEpisode("e1")!!.downloadState == DownloadState.NONE.name }
        }
        assertFalse("the oldest played download should be gone, was $oldest", oldest.exists())
        // 25 bytes against a 25 byte cap is satisfied, so the eviction stops here rather
        // than emptying the library.
        assertTrue("the newer played download should have been kept, was $newer", newer.exists())
        assertTrue("the unplayed download should have been kept, was $unplayed", unplayed.exists())
        assertEquals(
            DownloadState.DOWNLOADED.name,
            runBlocking { downloads.getEpisode("e2")!!.downloadState },
        )
        assertEquals(
            DownloadState.DOWNLOADED.name,
            runBlocking { downloads.getEpisode("e3")!!.downloadState },
        )
        // The summary is the user's only view of the cap, so it has to reflect the
        // eviction rather than the pre-eviction total.
        composeRule.waitUntilExactlyOneExists(
            hasText("Storage: 20 B of 25 B"),
            timeoutMillis = 5_000,
        )
    }

    // ------------------------------------------------------------- reconcile

    @Test
    fun openingDownloadsRemovesAnOrphanedFileButKeepsAnInFlightOne() {
        val kept = downloaded("e1", "Episode one", played = false, bytes = 10)
        // A file nothing points at: an interrupted write, or a row that was reset without
        // the delete landing. It is invisible on screen and it is storage the user cannot
        // get back, so the screen's own reconcile pass is what reclaims it.
        val orphan = File(downloadsRoot(), "leftover.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(4))
        }
        // A partial file for a download that is still in flight. It is equally unreferenced
        // by any finished row, and deleting it is how a resumable download loses its work.
        runBlocking { database.podcastDao().upsertEpisodes(listOf(queued("q1"))) }
        val inFlight = File(downloadsRoot(), "q1.mp3.part").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(6))
        }

        openDownloads()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            // Filesystem check driven by the screen's reconcile pass, which runs off the composition; only this pump lets the orphan delete land.
            composeRule.waitForIdle()
            !orphan.exists()
        }
        assertFalse("the orphaned file should have been reclaimed, was $orphan", orphan.exists())
        assertTrue("the in-flight partial should have been kept, was $inFlight", inFlight.exists())
        assertTrue("the completed download should have been kept, was $kept", kept.exists())
        // Reconcile only touches files: a queued episode is still queued afterwards, or a
        // download would silently vanish from under the worker.
        assertEquals(
            DownloadState.QUEUED.name,
            runBlocking { downloads.getEpisode("q1")!!.downloadState },
        )
        assertEquals(
            DownloadState.DOWNLOADED.name,
            runBlocking { downloads.getEpisode("e1")!!.downloadState },
        )
    }

    // ------------------------------------------------------------ unsubscribe

    @Test
    fun unsubscribingFromAShowTakesItsDownloadedAudioAndItsEpisodesWithIt() {
        val file = downloaded("e1", "Episode one", played = false, bytes = 10)
        val root = downloadsRoot()
        openSubscriptions()
        openShowOptions()

        composeRule.onNodeWithText("7 Unsubscribe", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("7 Unsubscribe", substring = true).performClick()
        // The dialog names the show, because "Unsubscribe" is also on the row the user just
        // pressed and there is more than one show in a real library.
        composeRule.waitUntilExactlyOneExists(
            hasText("Remove $SHOW_TITLE and its episodes?"),
            timeoutMillis = 5_000,
        )
        composeRule.onNode(hasText("Unsubscribe") and hasAnyAncestor(isDialog()) and hasClickAction()).performClick()

        composeRule.waitUntil(timeoutMillis = 5_000) {
            // Room read of the active shows after the dialog's "Unsubscribe"; the click does not pump.
            composeRule.waitForIdle()
            runBlocking { podcasts.activePodcasts().isEmpty() }
        }
        // The audio is the part an unsubscribe is easy to get wrong: the row disappears
        // from every list, so nothing on screen would ever reveal the file left behind.
        assertFalse("the downloaded audio should be gone, was $file", file.exists())
        assertFalse(
            "the show's download folder should be gone, was $root",
            root.exists(),
        )
        assertEquals(
            DownloadState.NONE.name,
            runBlocking { downloads.getEpisode("e1")!!.downloadState },
        )
        // And the user lands back where they started, on a library that knows it is empty.
        composeRule.waitUntilExactlyOneExists(
            hasText("No podcasts yet — open More to search or add a feed URL"),
            timeoutMillis = 5_000,
        )
    }

    // ---------------------------------------------------------------- helpers

    private fun downloadsRoot(): File = File(context.filesDir, "downloads/$podcastId")

    /** Seeds an episode that is genuinely on disk, and returns the file it is on. */
    private fun downloaded(id: String, title: String, played: Boolean, bytes: Int, playedAt: Long? = null): File {
        val file = File(downloadsRoot(), "$id.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(bytes))
        }
        runBlocking {
            database.podcastDao().upsertEpisodes(listOf(episode(id, title).copy(played = played, playedAt = playedAt)))
            downloads.markDownloaded(id, file.absolutePath, bytes.toLong())
        }
        return file
    }

    private fun queued(id: String): EpisodeEntity = episode(id, "Queued episode").copy(
        downloadState = DownloadState.QUEUED.name,
    )

    private fun episode(id: String, title: String) = EpisodeEntity(
        id = id,
        podcastId = podcastId,
        guid = id,
        title = title,
        descriptionHtml = null,
        link = null,
        audioUrl = "https://example.com/$id.mp3",
        audioLengthBytes = null,
        audioMimeType = null,
        durationSeconds = null,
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
        downloadState = DownloadState.NONE.name,
        downloadPath = null,
        downloadedBytes = 0,
        downloadTotalBytes = null,
        downloadError = null,
        firstSeenAt = 1_000,
        updatedAt = 1_000,
    )

    private fun openDownloads() {
        awaitHome()
        press(KeyEvent.KEYCODE_STAR)
        composeRule.waitUntilExactlyOneExists(hasText("More"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("4 Downloads").performClick()
        composeRule.waitUntilExactlyOneExists(hasText("Downloads"), timeoutMillis = 5_000)
    }

    private fun openSubscriptions() {
        awaitHome()
        press(KeyEvent.KEYCODE_STAR)
        composeRule.waitUntilExactlyOneExists(hasText("3 Subscriptions"), timeoutMillis = 5_000)
        composeRule.onNodeWithText("3 Subscriptions").performClick()
        composeRule.waitUntilExactlyOneExists(hasText(SHOW_TITLE), timeoutMillis = 5_000)
    }

    private fun openShowOptions() {
        // The subscriptions list holds focus, so OK opens the show and the show screen
        // takes focus itself; Star is the show's own options key.
        composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        composeRule.waitUntilExactlyOneExists(hasText("Episode one"), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_STAR)
        composeRule.waitUntilExactlyOneExists(hasText("Show options"), timeoutMillis = 5_000)
    }

    private fun awaitHome() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 10_000)
    }

    private fun press(keyCode: Int) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode) }
    }

    private companion object {
        const val SHOW_TITLE = "Storage Show"
    }
}
