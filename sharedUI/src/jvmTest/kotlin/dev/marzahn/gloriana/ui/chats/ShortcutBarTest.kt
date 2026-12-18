package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isNotFocused
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButton
import dev.marzahn.gloriana.logic.shortcuts.ShortcutFields
import dev.marzahn.gloriana.logic.shortcuts.insertableMacros
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.composer_hint_send
import dev.marzahn.gloriana.ui.resources.impersonate_button
import dev.marzahn.gloriana.ui.resources.improve_writing_busy_reason
import dev.marzahn.gloriana.ui.resources.improve_writing_empty_reason
import dev.marzahn.gloriana.ui.resources.improve_writing_label
import dev.marzahn.gloriana.ui.resources.macro_picker_search
import dev.marzahn.gloriana.ui.resources.message_not_while_reply
import dev.marzahn.gloriana.ui.resources.shortcut_add
import dev.marzahn.gloriana.ui.resources.shortcut_insert_macro
import dev.marzahn.gloriana.ui.resources.shortcut_insert_spoken
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private val Phone = 400.dp
private val Desktop = 1200.dp
private val Narrow = 200.dp
private val ViewportHeight = 600.dp
private val FadedRim = 3.dp
private const val FADED_INK = 0.15f
private val SharpRim = 28.dp
private const val SHARP_SHARE = 0.75f
private val CompactGutter = 16.dp
private val ExpandedGutter = 20.dp
private val TouchTargetMin = 48.dp
private const val SETTLED_MILLIS = 1_000L

@OptIn(ExperimentalTestApi::class)
class ShortcutBarTest {
  private val sceneBreak = ShortcutButton(Uuid.random(), ShortcutFields("Scene break", "\n* * *\n"))

  private class Taps {
    var addShortcuts = 0
    var impersonated = 0
    var sent = 0
    var improveWriting = 0
  }

  private fun ComposeUiTest.show(
    draft: TextFieldState,
    shortcuts: List<ShortcutButton> = listOf(sceneBreak),
    width: Dp = Phone,
    taps: Taps = Taps(),
    window: Window? = null,
    direction: LayoutDirection = LayoutDirection.Ltr,
    reducedMotion: Boolean = false,
    sendOnEnter: Boolean = enterSends,
    bottomInset: Dp = 0.dp,
    improveWriting: ImproveWritingState = ImproveWritingState.Ready,
    impersonateState: ImpersonateState =
      if (improveWriting == ImproveWritingState.Ready) ImpersonateState.Ready else ImpersonateState.Blocked,
  ) {
    setContent {
      Box(
        Modifier.size(width, ViewportHeight).background(Color.White).padding(bottom = bottomInset),
        contentAlignment = Alignment.BottomStart,
      ) {
        GlorianaTheme(WidthClass.of(width), reducedMotion = reducedMotion) {
          WithoutSystemBars {
            CompositionLocalProvider(
              LocalLayoutDirection provides direction,
              LocalWindowInfo provides (window ?: LocalWindowInfo.current),
              LocalSoftwareKeyboardController provides (window?.keyboard ?: LocalSoftwareKeyboardController.current),
            ) {
              Composer(draft, shortcuts, taps, sendOnEnter, impersonateState, improveWriting)
            }
          }
        }
      }
    }
    waitForIdle()
  }

  private class Window : WindowInfo {
    override var isWindowFocused by mutableStateOf(false)
    override val containerSize = IntSize(Desktop.value.toInt(), 800)
    val keyboard = Keyboard()
  }

  private class Keyboard : SoftwareKeyboardController {
    var shown = 0

    override fun show() {
      shown++
    }

    override fun hide() = Unit
  }

  @Composable
  private fun Composer(
    draft: TextFieldState,
    shortcuts: List<ShortcutButton>,
    taps: Taps,
    sendOnEnter: Boolean,
    impersonateState: ImpersonateState,
    improveWriting: ImproveWritingState,
  ) {
    ChatComposer(
      ComposerInput(draft, shortcuts, emptyFlow()),
      if (improveWriting == ImproveWritingState.Writing) ComposerButton.Stop else ComposerButton.Send,
      Impersonate("Ash", impersonateState),
      improveWriting,
      testComposerActions(
        onSend = { taps.sent++ },
        onImpersonate = { taps.impersonated++ },
        onAddShortcuts = { taps.addShortcuts++ },
        onImproveWriting = { taps.improveWriting++ },
      ),
      sendOnEnter,
    )
  }

  @HeavyUi
  @Test
  fun impersonateShowsOnlyInkPenWithWriteForMeDescriptionAndNoVisibleLabel() = runComposeUiTest {
    val taps = Taps()
    val label = runBlocking { getString(Res.string.impersonate_button) }
    show(TextFieldState(), width = Phone, taps = taps)

    val button = onNode(hasContentDescription(label) and hasClickAction())
    button.assertIsDisplayed()
    button.assertIsEnabled()
    onNode(hasText(label), useUnmergedTree = true).assertDoesNotExist()
    val bounds = button.getBoundsInRoot()
    assertEquals(ShortcutControlSize, bounds.right - bounds.left)
    assertEquals(ShortcutControlSize, bounds.bottom - bounds.top)

    button.performClick()
    assertEquals(1, taps.impersonated)

    button.performMouseInput { enter(center) }
    waitForIdle()
    onNode(hasText(label)).assertIsDisplayed()
  }

  @HeavyUi
  @Test
  fun impersonateIsDisabledWhileAReplyIsBeingWritten() = runComposeUiTest {
    val label = runBlocking { getString(Res.string.impersonate_button) }
    val blockedTooltip = runBlocking { getString(Res.string.message_not_while_reply) }
    show(TextFieldState(), width = Phone, impersonateState = ImpersonateState.Blocked)

    val button = onNode(hasContentDescription(label) and hasClickAction())
    button.assertIsNotEnabled()
    button.performMouseInput { enter(center) }
    waitForIdle()
    onNode(hasText(blockedTooltip)).assertIsDisplayed()
  }

  @HeavyUi
  @Test
  fun onTouchWithoutKeyHintsTheBarSitsFlushBelowTheFieldAndAboveTheBottomInset() = runComposeUiTest {
    val keyboard = 240.dp
    show(TextFieldState(), width = Phone, sendOnEnter = false, bottomInset = keyboard)
    val field = onNodeWithTag(COMPOSER_FIELD_TAG).getBoundsInRoot()
    val barBounds = bar().getBoundsInRoot()

    assertEquals(field.bottom, barBounds.top)
    assertEquals(ViewportHeight - keyboard, barBounds.bottom)
    assertEquals(48.dp, barBounds.height)
  }

  @HeavyUi
  @Test
  fun onTouchWithKeyHintsTheHintRowSitsFourDpBelowTheFieldAndFourDpAboveTheBar() = runComposeUiTest {
    show(TextFieldState(), width = Phone, sendOnEnter = true)
    val field = onNodeWithTag(COMPOSER_FIELD_TAG).getBoundsInRoot()
    val hint = onNode(hasText(runBlocking { getString(Res.string.composer_hint_send) })).getBoundsInRoot()
    val barBounds = bar().getBoundsInRoot()

    assertEquals(4.dp, hint.top - field.bottom)
    assertEquals(4.dp, barBounds.top - hint.bottom)
    assertEquals(0.dp, ViewportHeight - barBounds.bottom)
    assertEquals(48.dp, barBounds.height)
  }

  @HeavyUi
  @Test
  fun onExpandedWithoutKeyHintsTheBarSitsFourDpBelowTheFieldAndAboveTheBottomInset() = runComposeUiTest {
    val inset = 24.dp
    show(TextFieldState(), width = Desktop, sendOnEnter = false, bottomInset = inset)
    val field = onNodeWithTag(COMPOSER_FIELD_TAG).getBoundsInRoot()
    val barBounds = bar().getBoundsInRoot()
    val macro = onNode(hasContentDescription(runBlocking { getString(Res.string.shortcut_insert_macro) }))
      .getBoundsInRoot()

    assertEquals(4.dp, barBounds.top - field.bottom)
    assertEquals(4.dp, ViewportHeight - inset - barBounds.bottom)
    assertEquals(40.dp, barBounds.height)
    assertEquals(8.dp, macro.top - field.bottom)
    assertEquals(8.dp, ViewportHeight - inset - macro.bottom)
  }

  @HeavyUi
  @Test
  fun withKeyHintsTheHintRowSitsFourDpBelowTheFieldAndFourDpAboveTheBar() = runComposeUiTest {
    show(TextFieldState(), width = Desktop, sendOnEnter = true)
    val field = onNodeWithTag(COMPOSER_FIELD_TAG).getBoundsInRoot()
    val hint = onNode(hasText(runBlocking { getString(Res.string.composer_hint_send) })).getBoundsInRoot()
    val barBounds = bar().getBoundsInRoot()

    assertEquals(4.dp, hint.top - field.bottom)
    assertEquals(4.dp, barBounds.top - hint.bottom)
    assertEquals(4.dp, ViewportHeight - barBounds.bottom)
  }

  @HeavyUi
  @Test
  fun aTapWhileTheWindowIsAwayFocusesTheFieldAndShowsTheKeyboardOnceTheWindowIsBack() = runComposeUiTest {
    val draft = TextFieldState("")
    val window = Window()
    show(draft, window = window)

    onNode(spoken(sceneBreak)).performClick()
    onNode(spoken(sceneBreak)).performClick()
    waitForIdle()

    onNode(hasSetTextAction()).assert(isNotFocused())
    assertEquals(0, window.keyboard.shown)

    window.isWindowFocused = true
    waitForIdle()

    onNode(hasSetTextAction()).assert(isFocused())
    assertEquals(1, window.keyboard.shown)
  }

  private fun spoken(button: ShortcutButton): SemanticsMatcher =
    hasContentDescription(runBlocking { getString(Res.string.shortcut_insert_spoken, button.fields.label) })

  private fun ComposeUiTest.focusField() {
    onNode(hasSetTextAction()).performClick()
    waitForIdle()
  }

  private fun TextFieldState.select(range: TextRange) = edit { selection = range }

  @HeavyUi
  @Test
  fun aTapPutsTheTextAtTheCaretAndTheCaretAfterIt() = runComposeUiTest {
    val draft = TextFieldState("Before after")
    show(draft)
    focusField()
    draft.select(TextRange(6))

    onNode(spoken(sceneBreak)).performClick()
    waitForIdle()

    assertEquals("Before\n* * *\n after", draft.text.toString())
    assertEquals(TextRange(6 + sceneBreak.fields.text.length), draft.selection)
    onNode(hasSetTextAction()).assert(isFocused())
  }

  @HeavyUi
  @Test
  fun aTapReplacesTheSelection() = runComposeUiTest {
    val draft = TextFieldState("Keep drop keep")
    show(draft)
    focusField()
    draft.select(TextRange(5, 9))

    onNode(spoken(sceneBreak)).performClick()
    waitForIdle()

    assertEquals("Keep \n* * *\n keep", draft.text.toString())
  }

  @Test
  fun insertPlacesCaretInTheMiddleAtZeroPastEndOverSelectionAndKeepsSurrogatePairsWhole() {
    val middle = TextFieldState("Hi there")
    assertEquals(TextRange(9), middle.insert("(OOC: )", TextRange(3), caretIndex = 6))
    assertEquals("Hi (OOC: )there", middle.text.toString())

    val atZero = TextFieldState("Hi there")
    assertEquals(TextRange(3), atZero.insert("(OOC: )", TextRange(3), caretIndex = 0))
    assertEquals("Hi (OOC: )there", atZero.text.toString())

    val pastEnd = TextFieldState("Hi there")
    assertEquals(TextRange(10), pastEnd.insert("(OOC: )", TextRange(3), caretIndex = 99))
    assertEquals("Hi (OOC: )there", pastEnd.text.toString())

    val overSelection = TextFieldState("Keep drop keep")
    assertEquals(TextRange(11), overSelection.insert("(OOC: )", TextRange(5, 9), caretIndex = 6))
    assertEquals("Keep (OOC: ) keep", overSelection.text.toString())

    val surrogateFields = ShortcutFields("Stars", "🌙🌟!", caretOffset = 1)
    val surrogate = TextFieldState("a b")
    assertEquals(TextRange(4), surrogate.insert(surrogateFields.text, TextRange(2), surrogateFields.caretIndex))
    assertEquals("a 🌙🌟!b", surrogate.text.toString())

    val midSurrogate = TextFieldState("a b")
    assertEquals(TextRange(4), midSurrogate.insert("🌙🌟!", TextRange(2), caretIndex = 1))
  }

  @HeavyUi
  @Test
  fun aTapWithACaretOffsetLeavesTheComposerCaretThere() = runComposeUiTest {
    val ooc = ShortcutButton(Uuid.random(), ShortcutFields("OOC", "(OOC: )", caretOffset = 6))
    val draft = TextFieldState("Before after")
    show(draft, shortcuts = listOf(ooc))
    focusField()
    draft.select(TextRange(6))

    onNode(spoken(ooc)).performClick()
    waitForIdle()

    assertEquals("Before(OOC: ) after", draft.text.toString())
    assertEquals(TextRange(12), draft.selection)
    onNode(hasSetTextAction()).assert(isFocused())
  }

  @HeavyUi
  @Test
  fun aFieldNeverFocusedTakesTheTextAtItsEnd() = runComposeUiTest {
    val draft = TextFieldState("Kept draft", initialSelection = TextRange(0))
    show(draft)

    onNode(spoken(sceneBreak)).performClick()
    waitForIdle()

    assertEquals("Kept draft\n* * *\n", draft.text.toString())
    assertEquals(TextRange(draft.text.length), draft.selection)
  }

  @HeavyUi
  @Test
  fun aTapNeverSends() = runComposeUiTest {
    val taps = Taps()
    show(TextFieldState(), taps = taps)

    onNode(spoken(sceneBreak)).performClick()
    waitForIdle()

    assertEquals(0, taps.sent)
  }

  @HeavyUi
  @Test
  fun withNoButtonsTheBarOffersToAddShortcuts() = runComposeUiTest {
    val taps = Taps()
    show(TextFieldState(), shortcuts = emptyList(), taps = taps)

    onNode(hasText(getString(Res.string.shortcut_add)) and hasClickAction()).performClick()

    assertEquals(1, taps.addShortcuts)
  }

  @HeavyUi
  @Test
  fun theHelperListsEveryMacro() = runComposeUiTest {
    show(TextFieldState())
    openMacros()

    val count = insertableMacros.size
    onNode(hasText(getPluralString(Res.plurals.macro_picker_search, count, count))).assertExists()
    val list = onAllNodes(hasScrollToNodeAction()).onFirst()
    insertableMacros.forEach { macro ->
      list.performScrollToNode(hasText(macro.written))
      onNode(hasText(macro.written)).assertExists()
    }
  }

  @HeavyUi
  @Test
  fun theHelperInsertsThePickedMacroAndCloses() = runComposeUiTest {
    val draft = TextFieldState("Hi ")
    show(draft)
    focusField()
    draft.select(TextRange(3))
    openMacros()

    onNode(hasText("{{char}}") and hasClickAction()).performClick()
    waitForIdle()

    assertEquals("Hi {{char}}", draft.text.toString())
    onNode(hasText("{{char}}")).assertDoesNotExist()
  }

  @HeavyUi
  @Test
  fun anArgumentMacroIsInsertedInItsExampleForm() = runComposeUiTest {
    val draft = TextFieldState()
    show(draft)
    openMacros()

    onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText("{{roll:1d6}}"))
    onNode(hasText("{{roll:1d6}}") and hasClickAction()).performClick()
    waitForIdle()

    assertEquals("{{roll:1d6}}", draft.text.toString())
  }

  @HeavyUi
  @Test
  fun theMouseWheelScrollsTheBarSideways() = runComposeUiTest {
    val many = List(30) { ShortcutButton(Uuid.random(), ShortcutFields("Button $it", "Text $it")) }
    show(TextFieldState(), shortcuts = many, width = Desktop)
    val before = onNode(spoken(many.first())).getBoundsInRoot().left

    onNode(spoken(many.first())).performMouseInput {
      moveTo(center)
      scroll(3f)
    }
    waitForIdle()

    assertTrue(onNode(spoken(many.first())).getBoundsInRoot().left < before)
  }

  @HeavyScreenshot
  @Test
  fun atItsStartTheBarFadesOnlyTheEndWhereMoreLies() = runComposeUiTest {
    show(TextFieldState(), shortcuts = many())

    assertFaded(Edge.End)
    assertSharp(Edge.Start)
  }

  @HeavyScreenshot
  @Test
  fun scrolledToItsEndTheBarFadesOnlyTheStart() = runComposeUiTest {
    val shortcuts = many()
    show(TextFieldState(), shortcuts = shortcuts)

    bar().performScrollToNode(spoken(shortcuts.last()))
    waitForIdle()

    assertFaded(Edge.Start)
    assertSharp(Edge.End)
  }

  @HeavyScreenshot
  @Test
  fun inTheMiddleTheBarFadesBothEdges() = runComposeUiTest {
    val shortcuts = many()
    show(TextFieldState(), shortcuts = shortcuts)

    bar().performMouseInput {
      moveTo(center)
      scroll(3.25f)
    }
    waitForIdle()

    assertFaded(Edge.Start)
    assertFaded(Edge.End)
  }

  @HeavyScreenshot
  @Test
  fun rightToLeftScrolledToItsEndTheBarFadesOnlyItsRightEdge() = runComposeUiTest {
    val shortcuts = many()
    show(TextFieldState(), shortcuts = shortcuts, direction = LayoutDirection.Rtl)

    bar().performScrollToNode(spoken(shortcuts.last()))
    waitForIdle()

    assertFaded(Edge.Start)
    assertSharp(Edge.End)
  }

  @HeavyUi
  @Test
  fun aButtonReachedByKeyboardComesFullyClearOfTheFades() = runComposeUiTest {
    val shortcuts = many()
    show(TextFieldState(), shortcuts = shortcuts)
    val target = onNode(spoken(shortcuts[shortcuts.size / 2]))

    target.performSemanticsAction(SemanticsActions.RequestFocus)
    waitForIdle()

    target.assert(isFocused())
    assertClearOfTheFades(target)
  }

  @HeavyUi
  @Test
  fun tabbingAlongTheBarKeepsEachButtonClearOfTheFades() = runComposeUiTest {
    val shortcuts = many()
    show(TextFieldState(), shortcuts = shortcuts)
    onNode(spoken(shortcuts.first())).performSemanticsAction(SemanticsActions.RequestFocus)

    shortcuts.drop(1).dropLast(1).forEach { next ->
      bar().performKeyInput { pressKey(Key.Tab) }
      waitForIdle()

      onNode(spoken(next)).assert(isFocused())
      assertClearOfTheFades(onNode(spoken(next)))
    }
  }

  @HeavyScreenshot
  @Test
  fun theLastButtonReachedByKeyboardSitsAtTheEndWithNoFade() = runComposeUiTest {
    val shortcuts = many()
    show(TextFieldState(), shortcuts = shortcuts)
    val last = onNode(spoken(shortcuts.last()))

    last.performSemanticsAction(SemanticsActions.RequestFocus)
    waitForIdle()

    assertEquals(bar().getBoundsInRoot().right - CompactGutter, last.getBoundsInRoot().right)
    assertSharp(Edge.End)
  }

  @HeavyUi
  @Test
  fun theBarSpacesIconButtonsAndDividerPerSpecWithFullTouchTargetsOnCompact() = runComposeUiTest {
    val second = ShortcutButton(Uuid.random(), ShortcutFields("Whisper", "(whispers) "))
    val taps = Taps()
    show(TextFieldState(), shortcuts = listOf(sceneBreak, second), width = Phone, taps = taps)

    val barBounds = bar().getBoundsInRoot()
    val impersonate = onNode(hasContentDescription(runBlocking { getString(Res.string.impersonate_button) }))
    val improve = onNode(hasContentDescription(runBlocking { getString(Res.string.improve_writing_empty_reason) }))
    val macro = onNode(hasContentDescription(runBlocking { getString(Res.string.shortcut_insert_macro) }))
    val firstChip = onNode(spoken(sceneBreak)).getBoundsInRoot()
    val secondChip = onNode(spoken(second)).getBoundsInRoot()
    val impersonateBounds = impersonate.getBoundsInRoot()
    val improveBounds = improve.getBoundsInRoot()
    val macroBounds = macro.getBoundsInRoot()

    assertEquals(CompactGutter, impersonateBounds.left - barBounds.left)
    assertEquals(ShortcutControlSize, impersonateBounds.width)
    assertEquals(ShortcutControlSize, improveBounds.width)
    assertEquals(ShortcutControlSize, macroBounds.width)
    assertEquals(8.dp, improveBounds.left - impersonateBounds.right)
    assertEquals(8.dp, macroBounds.left - improveBounds.right)
    assertEquals(15.dp, firstChip.left - macroBounds.right)
    assertEquals(6.dp, secondChip.left - firstChip.right)

    listOf(impersonate, improve, macro).forEach { node ->
      val semantics = node.fetchSemanticsNode()
      val touch = semantics.touchBoundsInRoot
      with(semantics.layoutInfo.density) {
        assertTrue(touch.width.toDp() >= TouchTargetMin, "touch width ${touch.width.toDp()} < $TouchTargetMin")
        assertTrue(touch.height.toDp() >= TouchTargetMin, "touch height ${touch.height.toDp()} < $TouchTargetMin")
      }
    }

    val density = impersonate.fetchSemanticsNode().layoutInfo.density
    bar().performTouchInput {
      click(Offset(with(density) { (impersonateBounds.left - barBounds.left - 6.dp).toPx() }, centerY))
    }
    waitForIdle()
    assertEquals(1, taps.impersonated)

    bar().performTouchInput {
      click(Offset(with(density) { (impersonateBounds.right - barBounds.left + 2.dp).toPx() }, centerY))
    }
    waitForIdle()
    assertEquals(2, taps.impersonated)

    bar().performTouchInput {
      click(Offset(with(density) { (macroBounds.left - barBounds.left - 2.dp).toPx() }, centerY))
    }
    waitForIdle()
    val count = insertableMacros.size
    onNode(hasText(runBlocking { getPluralString(Res.plurals.macro_picker_search, count, count) })).assertExists()
  }

  @HeavyUi
  @Test
  fun onExpandedTheBarStartsOnTheExpandedGutterWithSameButtonSpacing() = runComposeUiTest {
    show(TextFieldState(), shortcuts = listOf(sceneBreak), width = Desktop)

    val barBounds = bar().getBoundsInRoot()
    val impersonate = onNode(hasContentDescription(runBlocking { getString(Res.string.impersonate_button) }))
      .getBoundsInRoot()
    val improve = onNode(hasContentDescription(runBlocking { getString(Res.string.improve_writing_empty_reason) }))
      .getBoundsInRoot()
    val macro = onNode(hasContentDescription(runBlocking { getString(Res.string.shortcut_insert_macro) }))
      .getBoundsInRoot()
    val firstChip = onNode(spoken(sceneBreak)).getBoundsInRoot()

    assertEquals(ExpandedGutter, impersonate.left - barBounds.left)
    assertEquals(8.dp, improve.left - impersonate.right)
    assertEquals(8.dp, macro.left - improve.right)
    assertEquals(15.dp, firstChip.left - macro.right)
  }

  private fun ComposeUiTest.assertClearOfTheFades(button: SemanticsNodeInteraction) {
    val barBounds = bar().getBoundsInRoot()
    val buttonBounds = button.getBoundsInRoot()
    assertTrue(buttonBounds.left >= barBounds.left + EdgeFadeWidth, "$buttonBounds under the start fade of $barBounds")
    assertTrue(buttonBounds.right <= barBounds.right - EdgeFadeWidth, "$buttonBounds under the end fade of $barBounds")
  }

  @HeavyUi
  @Test
  fun aButtonWiderThanTheSpaceBetweenTheFadesLinesUpWithTheStartFade() = runComposeUiTest {
    val wide = List(10) {
      ShortcutButton(Uuid.random(), ShortcutFields("A long shortcut label number $it", "Text $it"))
    }
    show(TextFieldState(), shortcuts = wide, width = Narrow)
    val target = onNode(spoken(wide[wide.size / 2]))

    target.performSemanticsAction(SemanticsActions.RequestFocus)
    waitForIdle()

    assertEquals(bar().getBoundsInRoot().left + EdgeFadeWidth, target.getBoundsInRoot().left)
  }

  @HeavyScreenshot
  @Test
  fun withReducedMotionAFadeShowsAtOnce() = runComposeUiTest {
    show(TextFieldState(), shortcuts = many(), reducedMotion = true)
    mainClock.autoAdvance = false

    bar().performMouseInput {
      moveTo(center)
      scroll(1f)
    }
    repeat(2) { mainClock.advanceTimeByFrame() }
    val atOnce = BarInk(bar()).strongestWithin(Edge.Start, SharpRim)
    mainClock.advanceTimeBy(SETTLED_MILLIS)
    val settled = BarInk(bar()).strongestWithin(Edge.Start, SharpRim)

    assertEquals(settled, atOnce, "two frames after scrolling the start fade shows $atOnce, settled $settled")
  }

  private enum class Edge { Start, End }

  private fun many() = List(30) { ShortcutButton(Uuid.random(), ShortcutFields("Shortcut $it", "Text $it")) }

  private fun ComposeUiTest.bar() = onNodeWithTag(SHORTCUT_BAR_TAG)

  private fun ComposeUiTest.assertFaded(edge: Edge) {
    assertButtonCutAt(edge)
    val rim = BarInk(bar()).strongestWithin(edge, FadedRim)
    assertTrue(rim <= FADED_INK, "the $edge edge shows ink $rim at its rim, expected a fade")
  }

  private fun ComposeUiTest.assertButtonCutAt(edge: Edge) {
    val barBounds = bar().getBoundsInRoot()
    val atLeft = (edge == Edge.Start) == (bar().fetchSemanticsNode().layoutInfo.layoutDirection == LayoutDirection.Ltr)
    val clickable = onAllNodes(hasClickAction())
    val buttons = clickable.fetchSemanticsNodes().indices.map { clickable[it].getUnclippedBoundsInRoot() }
    val cut = buttons.any { button ->
      if (atLeft) {
        button.left < barBounds.left && button.right > barBounds.left + FadedRim
      } else {
        button.right > barBounds.right && button.left < barBounds.right - FadedRim
      }
    }
    assertTrue(cut, "no button is cut at the $edge edge, so a fade there shows nothing")
  }

  private fun ComposeUiTest.assertSharp(edge: Edge) {
    val ink = BarInk(bar())
    val rim = ink.strongestWithin(edge, SharpRim)
    assertTrue(rim >= ink.full * SHARP_SHARE, "the $edge edge shows $rim of ${ink.full} at its rim, expected no fade")
  }

  private class BarInk(bar: SemanticsNodeInteraction) {
    private val pixels = bar.captureToImage().toPixelMap()
    private val node = bar.fetchSemanticsNode()
    private val ltr = node.layoutInfo.layoutDirection == LayoutDirection.Ltr
    private val density = node.layoutInfo.density
    private val ground = pixels.commonest()
    val full = columnInk(0 until pixels.width)

    fun strongestWithin(edge: Edge, rim: Dp): Float {
      val rimPx = with(density) { rim.roundToPx() }
      val atLeft = (edge == Edge.Start) == ltr
      return columnInk(if (atLeft) 0 until rimPx else pixels.width - rimPx until pixels.width)
    }

    private fun columnInk(columns: IntRange): Float =
      columns.maxOf { x -> (0 until pixels.height).maxOf { y -> pixels[x, y].distanceTo(ground) } }

    private fun PixelMap.commonest(): Color =
      (0 until width).flatMap { x -> (0 until height).map { y -> this[x, y] } }.groupingBy { it }.eachCount()
        .maxBy { it.value }.key

    private fun Color.distanceTo(other: Color) = maxOf(
      abs(red * alpha - other.red * other.alpha),
      abs(green * alpha - other.green * other.alpha),
      abs(blue * alpha - other.blue * other.alpha),
      abs(alpha - other.alpha),
    )
  }

  private fun ComposeUiTest.openMacros() {
    onNode(hasContentDescription(runBlocking { getString(Res.string.shortcut_insert_macro) })).performClick()
    waitForIdle()
  }

  @HeavyUi
  @Test
  fun improveWritingButtonTracksDraftAndDisablesMacrosAndShortcutsWhileRunning() = runComposeUiTest {
    val draft = TextFieldState("   ")
    val taps = Taps()
    show(draft, taps = taps, improveWriting = ImproveWritingState.Ready)
    val emptyReason = runBlocking { getString(Res.string.improve_writing_empty_reason) }
    onNode(hasContentDescription(emptyReason)).assertIsNotEnabled()

    draft.edit { replace(0, length, "helo world") }
    waitForIdle()
    onNode(hasContentDescription(runBlocking { getString(Res.string.improve_writing_label) }))
      .assertIsEnabled()
      .performClick()
    assertEquals(1, taps.improveWriting)
  }

  @HeavyUi
  @Test
  fun whileImproveWritingRunsMacrosAndShortcutButtonsShowTheirDisabledReason() = runComposeUiTest {
    val draft = TextFieldState("streaming...")
    show(draft, improveWriting = ImproveWritingState.Writing)
    val busy = runBlocking { getString(Res.string.improve_writing_busy_reason) }
    onNode(hasContentDescription(busy)).assertIsNotEnabled()
    onNode(hasContentDescription(runBlocking { getString(Res.string.shortcut_insert_spoken, sceneBreak.fields.label) }))
      .assertIsNotEnabled()
    onNode(hasContentDescription(runBlocking { getString(Res.string.message_not_while_reply) })).assertIsNotEnabled()
  }
}
