package com.crowleysimon.podcasts.testing.robots

import android.os.SystemClock
import android.view.KeyEvent
import android.view.Window
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelected

/** App-flow domains hosted by the real MainActivity. */
/** Exact raw Window.Callback sequence: no UI-thread wrapper, replacement or restoration is added. */
class CallKeyConsumeRobot : PodcastsActivityRobot() {
    fun dispatchCallRepeatsThroughWindow(): List<Pair<Int, Boolean>> {
        val handled = mutableListOf<Pair<Int, Boolean>>()
        val activity = composeRule.activity
        val window = activity.window
        val original = window.callback
        window.callback = object : Window.Callback by original {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                val result = original.dispatchKeyEvent(event)
                handled += event.action to result
                return result
            }
        }
        val downTime = SystemClock.uptimeMillis()
        window.callback.dispatchKeyEvent(KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CALL, 0))
        window.callback.dispatchKeyEvent(KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_CALL, 1))
        window.callback.dispatchKeyEvent(KeyEvent(downTime, downTime, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_CALL, 1))
        return handled
    }
}

open class DestructiveActionConfirmationFlowRobot : PodcastsActivityRobot()
open class DownloadStorageLifecycleFlowRobot : PodcastsActivityRobot()
open class DownloadsFlowRobot : PodcastsActivityRobot()
open class ExportLogsFlowRobot : PodcastsActivityRobot()
open class FocusMemoryAndWrapFlowRobot : PodcastsActivityRobot()
open class GlobalKeyMapFlowRobot : PodcastsActivityRobot()
open class GlobalKeyScreensFlowRobot : PodcastsActivityRobot()
open class HintBarColdStartRobot : PodcastsActivityRobot()
open class HintBarStyleFlowRobot : PodcastsActivityRobot()
open class HintBarRobot : PodcastsActivityRobot()
open class HomeFlowRobot : PodcastsActivityRobot()
open class KeyEventFlowRobot : PodcastsActivityRobot()
open class LicenceNotesFlowRobot : PodcastsActivityRobot()
open class MainActivityRecreationRobot : PodcastsActivityRobot()
open class MockFeedRefreshFlowRobot : PodcastsActivityRobot()
open class NowPlayingActionsFlowRobot : PodcastsActivityRobot()
open class OpmlImportRetryFlowRobot : PodcastsActivityRobot()
open class PlaybackServiceBehaviourRobot : PodcastsActivityRobot()
open class PlaybackSmokeRobot : PodcastsActivityRobot()
open class QueueActionsFlowRobot : PodcastsActivityRobot()
open class QueueFlowRobot : PodcastsActivityRobot()
open class RefreshPipelineFlowRobot : PodcastsActivityRobot()
open class RetryPathsFlowRobot : PodcastsActivityRobot()
class RouteSurfaceFlowRobot : PodcastsActivityRobot() {
    fun assertApacheRowExists() = composeRule.onAllNodes(hasText("Apache License 2.0"))
        .fetchSemanticsNodes()
        .let { org.junit.Assert.assertTrue("expected the Apache row, got $it", it.isNotEmpty()) }
}

open class SearchPreviewSubscribeRobot : PodcastsActivityRobot()
open class SettingsFlowRobot : PodcastsActivityRobot()
open class ShowEpisodeLinksChaptersFlowRobot : PodcastsActivityRobot()
open class ShowOptionsFlowRobot : PodcastsActivityRobot()
open class ShowRefreshRetryRobot : PodcastsActivityRobot()
open class SpeedSleepAndChaptersFlowRobot : PodcastsActivityRobot()
open class StatsScreenFlowRobot : PodcastsActivityRobot()
open class SystemIntentsPermissionsFlowRobot : PodcastsActivityRobot()
open class TextEntryGatesFlowRobot : PodcastsActivityRobot()
open class ThemeToggleRobot : PodcastsActivityRobot()

open class SettingsNotificationBannerRobot : PodcastsActivityRobot()

class SubscriptionsScreenFlowRobot : PodcastsActivityRobot() {
    fun chapterDescendantCount(chapter: String): Int = composeRule.onAllNodes(
        isSelected() and
            hasAnyAncestor(hasClickAction() and hasText("Fully-read show · Chaptered podcast")) and
            hasAnyAncestor(hasText(chapter, substring = true)) and
            hasAnyAncestor(isDialog()),
    ).assertCountEquals(1).fetchSemanticsNodes().size
}
