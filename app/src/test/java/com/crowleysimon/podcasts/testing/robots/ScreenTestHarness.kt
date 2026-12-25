package com.crowleysimon.podcasts.testing.robots

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasProgressBarRangeInfo
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.printToString
import androidx.compose.ui.test.requestFocus
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement

/** Plain Dp geometry; test bodies never receive a Compose semantics node. */
data class MeasuredRect(val left: Dp, val top: Dp, val right: Dp, val bottom: Dp) {
    val width: Dp get() = right - left
    val height: Dp get() = bottom - top
}

/** Receiver-qualified interactions only; no Compose member-selector is imported as a function. */
enum class RobotKey(internal val key: Key) {
    DirectionUp(Key.DirectionUp),
    DirectionDown(Key.DirectionDown),
    DirectionLeft(Key.DirectionLeft),
    DirectionRight(Key.DirectionRight),
    DirectionCenter(Key.DirectionCenter),
    Enter(Key.Enter),
    Tab(Key.Tab),
    Backspace(Key.Backspace),
    R(Key.R),
    One(Key.One),
    Two(Key.Two),
    Three(Key.Three),
}

abstract class ComposeRobot<R : ComposeTestRule> : TestRule {

    fun Modifier.strictWidth(widthDp: Int): Modifier = this.width(widthDp.dp)
    fun Modifier.strictWidth(width: androidx.compose.ui.unit.Dp): Modifier = this.width(width)
    fun Modifier.strictHeight(heightDp: Int): Modifier = this.height(heightDp.dp)
    fun Modifier.strictHeight(height: Dp): Modifier = this.height(height)

    fun newFocusRequester() = FocusRequester()
    fun Modifier.hostFocusRequester(requester: FocusRequester): Modifier = focusRequester(requester)
    fun Modifier.hostFocusChanges(onChange: (FocusState) -> Unit): Modifier = this.onFocusChanged(onChange)
    fun requestFocusFromIdle(requester: FocusRequester): Boolean = requesterFocus(requester)
    private fun requesterFocus(requester: FocusRequester): Boolean = composeRule.runOnIdle { requester.requestFocus() }

    protected abstract val composeRule: R

    final override fun apply(base: Statement, description: Description): Statement =
        composeRule.apply(base, description)

    fun idle() = composeRule.waitForIdle()
    fun <T> runOnIdle(action: () -> T): T = composeRule.runOnIdle(action)
    fun runOnUiThread(action: () -> Unit) = composeRule.runOnUiThread(action)
    fun pressKey(key: RobotKey) = composeRule.onRoot().performKeyInput { pressKey(key.key) }
    fun waitForIdle() = composeRule.waitForIdle()
    fun setContent(content: @Composable () -> Unit) = render(content)
    fun waitUntil(timeoutMillis: Long = 1_000, condition: () -> Boolean) = composeRule.waitUntil(timeoutMillis, condition)
    fun render(content: @Composable () -> Unit) = (composeRule as ComposeContentTestRule).setContent(content)

    protected fun nodeByText(text: String, substring: Boolean = false, ignoreCase: Boolean = false, useUnmergedTree: Boolean = false): SemanticsNodeInteraction =
        composeRule.onNode(hasText(text, substring, ignoreCase), useUnmergedTree)
    protected fun nodeByTag(tag: String, useUnmergedTree: Boolean = false) = composeRule.onNode(hasTestTag(tag), useUnmergedTree)
    protected fun nodeByContentDescription(description: String, substring: Boolean = false, ignoreCase: Boolean = false, useUnmergedTree: Boolean = false) =
        composeRule.onNode(hasContentDescription(description, substring, ignoreCase), useUnmergedTree)

    fun assertTextDisplayed(text: String, substring: Boolean = false, useUnmergedTree: Boolean = false) = nodeByText(text, substring = substring, useUnmergedTree = useUnmergedTree).assertIsDisplayed()
    fun assertTextAbsent(text: String, substring: Boolean = false, useUnmergedTree: Boolean = false) = nodeByText(text, substring = substring, useUnmergedTree = useUnmergedTree).assertDoesNotExist()
    fun assertTextExists(text: String, substring: Boolean = false, useUnmergedTree: Boolean = false) = nodeByText(text, substring = substring, useUnmergedTree = useUnmergedTree).assertExists()
    fun assertTextSelected(text: String, substring: Boolean = false, useUnmergedTree: Boolean = false) = nodeByText(text, substring = substring, useUnmergedTree = useUnmergedTree).assertIsSelected()
    fun assertTextNotSelected(text: String, substring: Boolean = false, useUnmergedTree: Boolean = false) = nodeByText(text, substring = substring, useUnmergedTree = useUnmergedTree).assertIsNotSelected()
    fun assertTextFocused(text: String, substring: Boolean = false, useUnmergedTree: Boolean = false) = nodeByText(text, substring = substring, useUnmergedTree = useUnmergedTree).assertIsFocused()
    fun assertTextNotFocused(text: String, substring: Boolean = false, useUnmergedTree: Boolean = false) = nodeByText(text, substring = substring, useUnmergedTree = useUnmergedTree).assertIsNotFocused()
    fun assertTextHasNoClickAction(text: String, substring: Boolean = false, useUnmergedTree: Boolean = false) = nodeByText(text, substring = substring, useUnmergedTree = useUnmergedTree).assertHasNoClickAction()
    fun clickText(text: String, substring: Boolean = false, useUnmergedTree: Boolean = false) = nodeByText(text, substring = substring, useUnmergedTree = useUnmergedTree).performClick()
    fun typeIntoText(text: String, substring: Boolean = false, useUnmergedTree: Boolean = false, value: String) = nodeByText(text, substring = substring, useUnmergedTree = useUnmergedTree).performTextInput(value)
    fun clearText(text: String, substring: Boolean = false, useUnmergedTree: Boolean = false) = nodeByText(text, substring = substring, useUnmergedTree = useUnmergedTree).performTextClearance()
    fun submitTextIme(text: String, substring: Boolean = false, useUnmergedTree: Boolean = false) = nodeByText(text, substring = substring, useUnmergedTree = useUnmergedTree).performImeAction()

    fun assertTagDisplayed(tag: String, useUnmergedTree: Boolean = false) = nodeByTag(tag, useUnmergedTree).assertIsDisplayed()
    fun assertTagAbsent(tag: String, useUnmergedTree: Boolean = false) = nodeByTag(tag, useUnmergedTree).assertDoesNotExist()
    fun assertTagExists(tag: String, useUnmergedTree: Boolean = false) = nodeByTag(tag, useUnmergedTree).assertExists()
    fun assertTagSelected(tag: String, useUnmergedTree: Boolean = false) = nodeByTag(tag, useUnmergedTree).assertIsSelected()
    fun assertTagNotSelected(tag: String, useUnmergedTree: Boolean = false) = nodeByTag(tag, useUnmergedTree).assertIsNotSelected()
    fun assertTagFocused(tag: String, useUnmergedTree: Boolean = false) = nodeByTag(tag, useUnmergedTree).assertIsFocused()
    fun assertTagNotFocused(tag: String, useUnmergedTree: Boolean = false) = nodeByTag(tag, useUnmergedTree).assertIsNotFocused()
    fun clickTag(tag: String, useUnmergedTree: Boolean = false) = nodeByTag(tag, useUnmergedTree).performClick()

    fun assertDescriptionDisplayed(description: String, substring: Boolean = false, useUnmergedTree: Boolean = false) =
        nodeByContentDescription(description, substring = substring, useUnmergedTree = useUnmergedTree).assertIsDisplayed()
    fun assertDescriptionAbsent(description: String, substring: Boolean = false, useUnmergedTree: Boolean = false) =
        nodeByContentDescription(description, substring = substring, useUnmergedTree = useUnmergedTree).assertDoesNotExist()
    fun assertDescriptionExists(description: String, substring: Boolean = false, useUnmergedTree: Boolean = false) =
        nodeByContentDescription(description, substring = substring, useUnmergedTree = useUnmergedTree).assertExists()
    fun clickDescription(description: String, substring: Boolean = false, useUnmergedTree: Boolean = false) =
        nodeByContentDescription(description, substring = substring, useUnmergedTree = useUnmergedTree).performClick()

    fun clickDialogText(text: String) = composeRule.onNode(hasText(text) and hasAnyAncestor(isDialog())).performClick()
    fun clickableDialogText(text: String) = composeRule.onNode(hasText(text) and hasAnyAncestor(isDialog()) and hasClickAction())
    fun clickActionableDialogText(text: String) = composeRule.onNode(hasText(text) and hasAnyAncestor(isDialog()) and hasClickAction()).performClick()
    fun clickActionableText(text: String) = composeRule.onNode(hasText(text) and hasClickAction()).performClick()
    fun clearDialogTextField(text: String) = composeRule.onNode(hasText(text) and hasAnyAncestor(isDialog()) and hasSetTextAction()).performTextClearance()
    fun typeIntoDialogTextField(text: String, value: String) = composeRule.onNode(hasText(text) and hasAnyAncestor(isDialog()) and hasSetTextAction()).performTextInput(value)
    fun focusDialogTextField(text: String) = composeRule.onNode(hasText(text) and hasAnyAncestor(isDialog()) and hasSetTextAction()).requestFocus()
    fun assertSelectedRow(text: String, substring: Boolean = false) = composeRule.onNode(isSelected() and hasAnyDescendant(hasText(text, substring = substring)), true).assertIsSelected()
    fun assertSelectedRowAbsent(text: String, substring: Boolean = false) = composeRule.onNode(isSelected() and hasAnyDescendant(hasText(text, substring = substring)), true).assertDoesNotExist()
    fun selectedRowCount(text: String, substring: Boolean = false) = composeRule.onAllNodes(isSelected() and hasAnyDescendant(hasText(text, substring = substring)), true).fetchSemanticsNodes().size
    fun selectedRowBounds(text: String, substring: Boolean = false) = composeRule.onNode(isSelected() and hasAnyDescendant(hasText(text, substring = substring)), true).getUnclippedBoundsInRoot().plain()
    fun assertSelectedNodeCount(count: Int) = composeRule.onAllNodes(isSelected(), true).assertCountEquals(count)
    fun selectedNodeCount() = composeRule.onAllNodes(isSelected(), true).fetchSemanticsNodes().size
    fun assertTaggedTextDisplayed(text: String, tag: String) = composeRule.onNode(hasTestTag(tag) and hasText(text)).assertIsDisplayed()
    fun assertDescribedTextDisplayed(text: String, description: String) = composeRule.onNode(hasText(text) and hasContentDescription(description)).assertIsDisplayed()
    fun assertTextInsideTagDisplayed(text: String, tag: String) = composeRule.onNode(hasText(text) and hasAnyAncestor(hasTestTag(tag))).assertIsDisplayed()
    fun assertTextInsideTagCount(count: Int, text: String, tag: String) = composeRule.onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag(tag))).assertCountEquals(count)
    fun clickFirstText(text: String) = composeRule.onAllNodes(hasText(text))[0].performClick()
    fun assertTaggedTextCount(count: Int, text: String, tag: String) = composeRule.onAllNodes(hasTestTag(tag) and hasText(text)).assertCountEquals(count)
    fun taggedTextCount(text: String, tag: String) = composeRule.onAllNodes(hasTestTag(tag) and hasText(text)).fetchSemanticsNodes().size
    fun textInsideTagCount(text: String, tag: String) = composeRule.onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag(tag))).fetchSemanticsNodes().size
    fun anyTextNodeCount(first: String, second: String) = composeRule.onAllNodes(hasText(first) or hasText(second)).fetchSemanticsNodes().size

    fun clickFirstTextWithAncestor(text: String, tag: String) = composeRule.onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag(tag)))[0].performClick()
    fun scrollToText(text: String) = composeRule.onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToNode(hasText(text))

    private fun textField() = composeRule.onNode(hasSetTextAction())
    fun typeIntoTextField(value: String) = textField().performTextInput(value)
    fun assertTextInputNotFocused() = textField().assertIsNotFocused()
    fun assertTextInputFocused() = textField().assertIsFocused()
    fun assertTextInputText(value: String) = textField().assertTextEquals(value)
    fun clearTextInput() = textField().performTextClearance()
    fun submitTextInput() = textField().performImeAction()

    fun textCount(text: String, substring: Boolean = false, ignoreCase: Boolean = false, useUnmergedTree: Boolean = false) = composeRule.onAllNodes(hasText(text, substring, ignoreCase), useUnmergedTree).fetchSemanticsNodes().size
    fun tagCount(tag: String, useUnmergedTree: Boolean = false) = composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree).fetchSemanticsNodes().size
    fun assertTextCount(count: Int, text: String, substring: Boolean = false, useUnmergedTree: Boolean = false) = composeRule.onAllNodes(hasText(text, substring), useUnmergedTree).assertCountEquals(count)
    fun assertTagCount(count: Int, tag: String, useUnmergedTree: Boolean = false) = composeRule.onAllNodes(hasTestTag(tag), useUnmergedTree).assertCountEquals(count)
    fun awaitExactText(text: String, substring: Boolean = false, ignoreCase: Boolean = false, timeoutMillis: Long = 5_000) = composeRule.waitUntilExactlyOneExists(hasText(text, substring, ignoreCase), timeoutMillis)
    fun awaitExactTag(tag: String, timeoutMillis: Long = 5_000) = composeRule.waitUntilExactlyOneExists(hasTestTag(tag), timeoutMillis)
    fun awaitExactDescription(description: String, substring: Boolean = false, timeoutMillis: Long = 5_000) = composeRule.waitUntilExactlyOneExists(hasContentDescription(description, substring), timeoutMillis)
    fun awaitAnyText(text: String, substring: Boolean = false, ignoreCase: Boolean = false, timeoutMillis: Long = 5_000) = composeRule.waitUntilAtLeastOneExists(hasText(text, substring, ignoreCase), timeoutMillis)
    fun awaitAnyDescription(description: String, substring: Boolean = false, timeoutMillis: Long = 5_000) = composeRule.waitUntilAtLeastOneExists(hasContentDescription(description, substring), timeoutMillis)
    fun awaitAnyTag(tag: String, timeoutMillis: Long = 5_000) = composeRule.waitUntilAtLeastOneExists(hasTestTag(tag), timeoutMillis)
    fun awaitAbsentText(text: String, substring: Boolean = false, ignoreCase: Boolean = false, timeoutMillis: Long = 5_000) = composeRule.waitUntilDoesNotExist(hasText(text, substring, ignoreCase), timeoutMillis)
    fun awaitAbsentDescription(description: String, substring: Boolean = false, timeoutMillis: Long = 5_000) = composeRule.waitUntilDoesNotExist(hasContentDescription(description, substring), timeoutMillis)
    fun awaitAbsentTag(tag: String, timeoutMillis: Long = 5_000) = composeRule.waitUntilDoesNotExist(hasTestTag(tag), timeoutMillis)
    fun awaitTextInput(timeoutMillis: Long = 5_000) = composeRule.waitUntilExactlyOneExists(hasSetTextAction(), timeoutMillis)
    fun awaitExactTextInput(timeoutMillis: Long = 5_000) = awaitTextInput(timeoutMillis)
    fun awaitAnyTextInput(timeoutMillis: Long = 5_000) = composeRule.waitUntilAtLeastOneExists(hasSetTextAction(), timeoutMillis)
    fun awaitAbsentTextInput(timeoutMillis: Long = 5_000) = composeRule.waitUntilDoesNotExist(hasSetTextAction(), timeoutMillis)

    fun rootBounds() = composeRule.onRoot().getUnclippedBoundsInRoot().plain()
    fun clippedRootBounds() = composeRule.onRoot().getBoundsInRoot().plain()
    fun textBounds(text: String, substring: Boolean = false, useUnmergedTree: Boolean = false) = nodeByText(text, substring = substring, useUnmergedTree = useUnmergedTree).getUnclippedBoundsInRoot().plain()
    fun clippedTextBounds(text: String, substring: Boolean = false, useUnmergedTree: Boolean = false) = nodeByText(text, substring = substring, useUnmergedTree = useUnmergedTree).getBoundsInRoot().plain()
    fun tagBounds(tag: String, useUnmergedTree: Boolean = false) = nodeByTag(tag, useUnmergedTree).getUnclippedBoundsInRoot().plain()
    fun clippedTagBounds(tag: String, useUnmergedTree: Boolean = false) = nodeByTag(tag, useUnmergedTree).getBoundsInRoot().plain()
    fun descriptionBounds(description: String, substring: Boolean = false) = nodeByContentDescription(description, substring = substring).getUnclippedBoundsInRoot().plain()
    fun captureRoot(): ImageBitmap = composeRule.onRoot().captureToImage()
    fun rootSemanticsTree(): String = composeRule.onRoot().printToString()

    /** Preserve the original bounded root-key scroll helper exactly. */
    fun pressDownUntilRowDisplayed(text: String, maxPresses: Int = 20) {
        repeat(maxPresses) {
            val shown = runCatching { nodeByText(text).assertIsDisplayed() }.isSuccess
            if (shown) return
            composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        }
        nodeByText(text).assertIsDisplayed()
    }

    fun pressDirectionDown() = composeRule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
    fun pressDirectionUp() = composeRule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
    fun pressDirectionRight() = composeRule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
    fun pressDirectionLeft() = composeRule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
    fun pressDirectionCenter() = composeRule.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
    fun pressBackspace() = composeRule.onRoot().performKeyInput { pressKey(Key.Backspace) }

    fun assertTagProgress(tag: String, value: Float, range: ClosedFloatingPointRange<Float>) =
        nodeByTag(tag).assert(hasProgressBarRangeInfo(ProgressBarRangeInfo(value, range)))
    protected fun assertTextTagProgress(tag: String, text: String, value: Float, range: ClosedFloatingPointRange<Float>) =
        composeRule.onNode(hasTestTag(tag) and hasText(text)).assert(hasProgressBarRangeInfo(ProgressBarRangeInfo(value, range)))
    fun assertProgressBarExists(value: Float, range: ClosedFloatingPointRange<Float>) = composeRule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(value, range))).assertExists()
    fun assertProgressBarDisplayed(value: Float, range: ClosedFloatingPointRange<Float>) = composeRule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(value, range))).assertIsDisplayed()
    fun assertProgressBarAbsent(value: Float, range: ClosedFloatingPointRange<Float>) = composeRule.onNode(hasProgressBarRangeInfo(ProgressBarRangeInfo(value, range))).assertDoesNotExist()
    fun displayedTextBounds(text: String, substring: Boolean = false, useUnmergedTree: Boolean = false): MeasuredRect {
        nodeByText(text, substring = substring, useUnmergedTree = useUnmergedTree).assertIsDisplayed()
        return textBounds(text, substring, useUnmergedTree)
    }

    fun DpRect.plain() = MeasuredRect(left, top, right, bottom)
    fun themeLabel() = nodeByText("Theme: ", substring = true)
        .fetchSemanticsNode()
        .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
        .first()
        .text
}

open class ScreenTestHarness : ComposeRobot<ComposeContentTestRule>() {
    override val composeRule: ComposeContentTestRule = androidx.compose.ui.test.junit4.v2.createComposeRule()
}

/** Intentional legacy-v1 host: dialog focus depends on its coroutine scheduling. */
open class LegacyScreenTestHarness : ComposeRobot<ComposeContentTestRule>() {
    @Suppress("DEPRECATION")
    override val composeRule: ComposeContentTestRule = androidx.compose.ui.test.junit4.createComposeRule()
}
