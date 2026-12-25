package com.crowleysimon.podcasts.testing.robots

import androidx.compose.ui.test.performScrollToNode

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasParent
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText

/** Focus-owner screens retain the same real v2 content rule as isolated screens. */
open class FocusContentHarness : ScreenTestHarness()

/** Isolated per-screen domains using the original v2 content host. */
open class AddUrlScreenRobot : ScreenTestHarness()
open class ChaptersHeaderRobot : ScreenTestHarness()
open class ChaptersScreenRobot : ScreenTestHarness()

open class DownloadsMoreScreenRobot : ScreenTestHarness()
open class DownloadsScreenArtworkRobot : ScreenTestHarness()
open class DownloadsScreenStorageRowRobot : ScreenTestHarness()
open class DpadListFocusRobot : FocusContentHarness()
open class DpadListNumberRobot : FocusContentHarness()
open class DpadListWrapRobot : FocusContentHarness()
open class EpisodeRowNarrowWidthRobot : ScreenTestHarness()
open class EpisodeRowRobot : ScreenTestHarness()
open class HomeTabsRobot : FocusContentHarness()
open class LicenceTextScreenRobot : ScreenTestHarness()
open class LicencesScreenRobot : ScreenTestHarness()
open class LinksScreenRobot : ScreenTestHarness()
open class MiniPlayerFocusRobot : FocusContentHarness()
open class MiniPlayerGlyphRobot : ScreenTestHarness()
open class MiniPlayerPlacementRobot : ScreenTestHarness()
open class MoreScreenRenderRobot : ScreenTestHarness()
open class MoreScreenRobot : ScreenTestHarness()
open class NowPlayingEmptyStateRobot : ScreenTestHarness()
open class NowPlayingHintScreenRobot : ScreenTestHarness()
open class NowPlayingMoreScreenRobot : ScreenTestHarness()
open class NowPlayingMoreRobot : ScreenTestHarness()
open class NowPlayingNarrowWidthRobot : ScreenTestHarness()
open class PodcastRowRobot : ScreenTestHarness()
open class PreviewScreenRenderRobot : ScreenTestHarness()
open class QueueMoreScreenRobot : ScreenTestHarness()
open class QueueNowPlayingRowRobot : ScreenTestHarness()
open class QueueRowRobot : ScreenTestHarness()
open class QueueScreenRobot : ScreenTestHarness()
open class SearchScreenRobot : ScreenTestHarness()
open class SettingsEntryRowsRobot : ScreenTestHarness()
open class SettingsHorizontalRobot : ScreenTestHarness()
open class ShowMoreScreenRobot : ScreenTestHarness()
open class ShowScreenFocusRobot : ScreenTestHarness()
open class SleepPickerScreenRobot : ScreenTestHarness()
open class SpeedPickerScreenRobot : ScreenTestHarness()
open class StatsScreenRobot : ScreenTestHarness()
