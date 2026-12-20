package com.crowleysimon.podcasts

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.KeyEvent
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.crowleysimon.podcasts.data.PodcastRepository
import com.crowleysimon.podcasts.data.PodcastsDatabase
import com.crowleysimon.podcasts.diagnostics.DiagnosticLog
import com.crowleysimon.podcasts.testing.dispatchKey
import com.crowleysimon.podcasts.testing.nextStartedIntent
import com.crowleysimon.podcasts.testing.pressDownUntilRowDisplayed
import dagger.hilt.android.testing.HiltAndroidRule
import dagger.hilt.android.testing.HiltAndroidTest
import dagger.hilt.android.testing.HiltTestApplication
import java.io.OutputStream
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@HiltAndroidTest
@RunWith(RobolectricTestRunner::class)
@Config(application = HiltTestApplication::class, sdk = [34], qualifiers = "w360dp-h800dp")
class ExportLogsFlowTest {
    @get:Rule(order = 0)
    val hiltRule = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Inject
    lateinit var podcasts: PodcastRepository

    @Inject
    lateinit var database: PodcastsDatabase

    @Inject
    lateinit var log: DiagnosticLog

    @Before
    fun setUp() {
        hiltRule.inject()
        runBlocking {
            database.clearAllTables()
            val id = podcasts.addPodcast(
                "Export Show",
                "https://export.example/feed.xml",
                null,
                null,
                null,
                null,
            )
            database.podcastDao().upsertPodcast(
                database.podcastDao().getPodcast(id)!!.copy(
                    lastResult = "error",
                    errorMessage = "HTTP 502",
                ),
            )
        }
    }

    private fun press(keyCode: Int) {
        composeRule.runOnUiThread { composeRule.activity.dispatchKey(keyCode) }
        composeRule.waitForIdle()
    }

    private fun openSettingsAndFocusExportLogs() {
        composeRule.waitUntilExactlyOneExists(hasText("Podcasts"), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_STAR)
        composeRule.waitUntilExactlyOneExists(hasText("8 Settings", substring = true), timeoutMillis = 5_000)
        press(KeyEvent.KEYCODE_8)
        composeRule.waitUntilExactlyOneExists(hasText("Theme: ", substring = true), timeoutMillis = 5_000)
        composeRule.pressDownUntilRowDisplayed("Export logs", maxPresses = 30)
    }

    private val started = mutableListOf<Intent>()

    private fun collectStarted() {
        composeRule.activity.nextStartedIntent()?.let { intent ->
            if (started.none { it === intent }) started += intent
        }
        while (true) {
            val forResult = shadowOf(composeRule.activity).nextStartedActivityForResult ?: break
            if (started.none { it === forResult.intent }) started += forResult.intent
        }
    }

    private fun awaitStarted(action: String): Intent {
        composeRule.waitUntil(timeoutMillis = 10_000) {
            collectStarted()
            started.any { it.action == action }
        }
        return started.first { it.action == action }
    }

    private fun recordingStream(sink: StringBuilder): OutputStream = object : OutputStream() {
        override fun write(b: Int) {
            sink.append(b.toChar())
        }
    }

    @Test
    fun exportLogsOpensTheDocumentPickerAndWritesTheReport() {
        val marker = "export-flow-marker-${System.nanoTime()}"
        log.info("test", marker)
        openSettingsAndFocusExportLogs()
        val uri = Uri.parse("content://test/podcasts-logs.txt")
        val written = StringBuilder()
        shadowOf(composeRule.activity.contentResolver).registerOutputStream(
            uri,
            recordingStream(written),
        )

        composeRule.onNodeWithText("Export logs").performClick()

        val intent = awaitStarted(Intent.ACTION_CREATE_DOCUMENT)
        assertEquals("text/plain", intent.type)
        val title = intent.getStringExtra(Intent.EXTRA_TITLE)
        assertTrue(
            "unexpected suggested log name: $title",
            title?.matches(Regex("podcasts-logs-\\d{8}-\\d{6}\\.txt")) == true,
        )
        shadowOf(composeRule.activity).receiveResult(
            intent,
            Activity.RESULT_OK,
            Intent().setData(uri),
        )

        composeRule.waitUntilExactlyOneExists(hasText("Logs exported"), timeoutMillis = 10_000)
        val report = written.toString()
        assertTrue("report must include the event marker:\n$report", report.contains(marker))
        assertTrue("report must include the failing show:\n$report", report.contains("Export Show"))
        assertTrue("report must include the show error:\n$report", report.contains("errorMessage=HTTP 502"))
    }

    @Test
    fun cancellingThePickerWritesNothingAndShowsNoStatus() {
        openSettingsAndFocusExportLogs()
        val uri = Uri.parse("content://test/podcasts-logs-cancelled.txt")
        val written = StringBuilder()
        shadowOf(composeRule.activity.contentResolver).registerOutputStream(
            uri,
            recordingStream(written),
        )

        composeRule.onNodeWithText("Export logs").performClick()

        val intent = awaitStarted(Intent.ACTION_CREATE_DOCUMENT)
        shadowOf(composeRule.activity).receiveResult(
            intent,
            Activity.RESULT_CANCELED,
            Intent().setData(uri),
        )
        repeat(5) {
            composeRule.waitForIdle()
            Thread.sleep(10)
        }

        assertTrue("a cancelled export must not write a file", written.isEmpty())
        assertFalse(
            "a cancelled export must not report an error",
            composeRule.onAllNodes(hasText("Export failed")).fetchSemanticsNodes().isNotEmpty(),
        )
        assertFalse(
            "a cancelled export must not report success",
            composeRule.onAllNodes(hasText("Logs exported")).fetchSemanticsNodes().isNotEmpty(),
        )
    }
}
