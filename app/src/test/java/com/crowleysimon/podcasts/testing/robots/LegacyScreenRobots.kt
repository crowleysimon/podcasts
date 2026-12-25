package com.crowleysimon.podcasts.testing.robots

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected

/** Intentional legacy-v1 content host; dialog timing remains on the original rule. */
open class NowPlayingEmptyStateLayoutRobot : LegacyScreenTestHarness()

open class ConfirmDialogRowFocusRobot : LegacyScreenTestHarness() {
    fun assertSelectedDialogRow(text: String) {
        nodeByText(text).assertIsSelected()
    }
}

open class DownloadsMoreScreenDialogFocusRobot : LegacyScreenTestHarness() {
    fun assertDeleteAllRowSelected(text: String) {
        nodeByText(text).assertIsSelected()
    }
}
