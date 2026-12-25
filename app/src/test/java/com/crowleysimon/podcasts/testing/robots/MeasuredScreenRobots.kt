package com.crowleysimon.podcasts.testing.robots

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult

data class TextLayoutMeasurements(
    val lineCount: Int,
    val hasVisualOverflow: Boolean,
    val didOverflowWidth: Boolean,
    val didOverflowHeight: Boolean,
    private val ellipsizedLines: Set<Int>,
) {
    fun isLineEllipsized(line: Int) = line in ellipsizedLines
}

internal fun TextLayoutResult.measurements() = TextLayoutMeasurements(
    lineCount = lineCount,
    hasVisualOverflow = hasVisualOverflow,
    didOverflowWidth = didOverflowWidth,
    didOverflowHeight = didOverflowHeight,
    ellipsizedLines = (0 until lineCount).filterTo(mutableSetOf()) { isLineEllipsized(it) },
)

open class RowTextEllipsisRobot : ScreenTestHarness() {
    fun textLayout(text: String, substring: Boolean = false): TextLayoutMeasurements {
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNode(hasText(text, substring = substring), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single().measurements()
    }
}

open class LongRowTextEllipsisRobot : ScreenTestHarness() {
    fun textLayout(text: String): TextLayoutMeasurements {
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule.onNode(hasText(text), useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        return layouts.single().measurements()
    }
}
