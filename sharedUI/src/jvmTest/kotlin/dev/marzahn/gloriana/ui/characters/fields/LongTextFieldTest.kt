package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.test.withKeysDown
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.components.BarLine
import dev.marzahn.gloriana.ui.components.CaretClearance
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.FieldMetrics
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.WindowFocusHost
import dev.marzahn.gloriana.ui.components.commandKeyIsMeta
import dev.marzahn.gloriana.ui.navigation.LocalSafeArea
import dev.marzahn.gloriana.ui.lists.ScrollViewport
import dev.marzahn.gloriana.ui.lists.rememberScrollViewport
import dev.marzahn.gloriana.ui.testing.PlatformMinimumTouchTarget
import dev.marzahn.gloriana.ui.testing.commandKey
import dev.marzahn.gloriana.ui.testing.textLayout
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private const val LABEL = "Scenario"
private const val WRITTEN = "A **ball** at the palace."
private const val THREE_BLANK_LINES = "\n\n"
private const val INSERT_USER = "Insert user, Your Persona's name"
private const val INSERT_FIRST = "Insert char, The Character's name"
private const val INSERT_LAST =
  "Insert decglobalvar, Subtracts 1 from a variable shared across chats and shows the result"
private val AllMacros =
  hasContentDescription(if (commandKeyIsMeta) "All macros, Shift Command J" else "All macros, Control Shift J")
private val ClosesAllMacros = hasContentDescription("Back") or hasContentDescription("Close")
private val FocusedField = isFocused() and hasSetTextAction()
private val FocusedRow =
  isFocused() and hasContentDescription("Insert ", substring = true) and hasAnyAncestor(isDialog())
private val LongText = (1..120).joinToString("\n") { "Line $it of the scenario." }

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class LongTextFieldTest {
  private var text by mutableStateOf("")
  private lateinit var viewport: ScrollViewport
  private lateinit var focusManager: FocusManager
  private val focus = FocusRequester()

  private fun ComposeUiTest.page(initial: String, macros: FieldMacros = FieldMacros.Standard, fields: Int = 1) {
    text = initial
    setContent {
      CompositionLocalProvider(LocalSafeArea provides WindowInsets(0)) {
        GlorianaTheme(WidthClass.Compact) {
          focusManager = LocalFocusManager.current
          WindowFocusHost { host ->
            Box(host) {
              viewport = rememberScrollViewport()
              DetailPage(PageBack("All Characters", onBack = {}), viewport = viewport) {
                Spacer(Modifier.height(200.dp))
                repeat(fields) { index ->
                  val requester = if (index == 0) focus else remember { FocusRequester() }
                  LabelledField(LABEL) { LongTextField(LABEL, text, { text = it }, focus = requester, macros = macros) }
                }
              }
            }
          }
        }
      }
    }
  }

  private fun ComposeUiTest.field(): SemanticsNodeInteraction = onNode(hasSetTextAction())

  private fun ComposeUiTest.selection(): TextRange =
    field().fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]

  private fun ComposeUiTest.awaitFocused() =
    waitUntil { onAllNodes(FocusedField).fetchSemanticsNodes().isNotEmpty() }

  private fun ComposeUiTest.select(range: TextRange) {
    field().performSemanticsAction(SemanticsActions.SetSelection) { val _ = it(range.start, range.end, false) }
  }

  private fun ComposeUiTest.px(dp: Dp): Float = with(density) { dp.toPx() }

  private fun SemanticsNodeInteraction.unclippedBounds(): Rect =
    fetchSemanticsNode().let { Rect(it.positionInRoot, it.size.toSize()) }

  private fun ComposeUiTest.caretBottomInRoot(): Float {
    val node = onNode(FocusedField).fetchSemanticsNode()
    val caret = node.config[SemanticsProperties.TextSelectionRange].end
    val layout = node.textLayout()
    val fieldPadding = FieldMetrics.of(WidthClass.Compact, labelled = true)
      .padding(singleLine = false, endsInButton = false)
    val textTop = node.size.height - px(fieldPadding.calculateBottomPadding()) - layout.size.height
    return node.positionInRoot.y + textTop + layout.getCursorRect(caret).bottom
  }

  private fun ComposeUiTest.lowestClearCaret(): Float =
    onNodeWithTag(MACRO_ROW_TAG).unclippedBounds().top - px(BarLine) - px(CaretClearance)

  private fun ComposeUiTest.pressShortcut() = field().performKeyInput {
    withKeysDown(listOf(commandKey, Key.ShiftLeft)) { pressKey(Key.J) }
  }

  private fun ComposeUiTest.openAllMacrosByShortcut(selected: TextRange = TextRange(0)) {
    runOnIdle { focus.requestFocus() }
    awaitFocused()
    select(selected)
    pressShortcut()
    waitUntil { onAllNodes(FocusedRow).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.pressOnRow(key: Key) {
    onNode(FocusedRow).performKeyInput { pressKey(key) }
    waitForIdle()
  }

  private fun ComposeUiTest.focusedRow(): String =
    onNode(FocusedRow).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()

  private fun ComposeUiTest.macroRowShown() = onAllNodes(hasTestTag(MACRO_ROW_TAG)).fetchSemanticsNodes().isNotEmpty()

  @Test
  fun theFieldShowsTheTextAsWrittenAndEditsIt() = runComposeUiTest {
    page(WRITTEN)

    field().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(WRITTEN)))
    field().performSemanticsAction(SemanticsActions.SetText) { val _ = it(AnnotatedString("Rewritten.")) }
    assertEquals("Rewritten.", text)
  }

  @Test
  fun tappingALineFarDownEditsThereAndNothingMovesOnTheWayInOrOut() = runComposeUiTest {
    page(LongText)
    runBlocking { viewport.scroll.scrollTo(viewport.scroll.maxValue / 2) }
    waitForIdle()
    val scrolled = viewport.scroll.value
    val top = field().fetchSemanticsNode().boundsInRoot.top

    field().performTouchInput { click(Offset(centerX, 400f - top)) }
    awaitFocused()
    waitForIdle()

    assertEquals(scrolled, viewport.scroll.value)
    assertEquals(top, field().fetchSemanticsNode().boundsInRoot.top)
    assertTrue(selection().collapsed)
    assertNotEquals(LongText.length, selection().start)
    assertTrue(LongText.substring(0, selection().start).count { it == '\n' } > 20, "caret at ${selection()}")

    runOnIdle { focusManager.clearFocus() }
    waitForIdle()

    assertEquals(scrolled, viewport.scroll.value)
    assertEquals(top, field().fetchSemanticsNode().boundsInRoot.top)
  }

  @Test
  fun focusingTheFieldWithoutATapPutsTheCaretAtTheEnd() = runComposeUiTest {
    page(WRITTEN)

    runOnIdle { focus.requestFocus() }
    awaitFocused()

    assertEquals(TextRange(WRITTEN.length), selection())
  }

  @Test
  fun aCaretBehindTheMacroRowScrollsUpToClearIt() = runComposeUiTest {
    page(LongText)
    assertEquals(0, viewport.scroll.value)

    runOnIdle { focus.requestFocus() }
    awaitFocused()
    waitUntil { macroRowShown() }
    waitForIdle()

    assertEquals(lowestClearCaret(), caretBottomInRoot(), absoluteTolerance = 1f)
  }

  @Test
  fun tabThroughLongFieldsKeepsEachCaretClearOfTheMacroRow() = runComposeUiTest {
    val fields = 12
    page(THREE_BLANK_LINES, fields = fields)
    runOnIdle { focus.requestFocus() }
    awaitFocused()
    waitUntil { macroRowShown() }

    val visited = List(fields) { index ->
      if (index > 0) onNode(FocusedField).performKeyInput { pressKey(Key.Tab) }
      waitForIdle()
      assertTrue(caretBottomInRoot() <= lowestClearCaret() + 1f, "field $index's caret is behind the macro row")
      onNode(FocusedField).fetchSemanticsNode().id
    }

    assertEquals(fields, visited.toSet().size)
    assertTrue(viewport.scroll.value > 0)
  }

  @Test
  fun theMacroRowShowsOnlyWhileTheFieldIsFocused() = runComposeUiTest {
    page(WRITTEN)
    assertTrue(!macroRowShown())

    runOnIdle { focus.requestFocus() }
    awaitFocused()
    waitUntil { macroRowShown() }

    runOnIdle { focusManager.clearFocus() }
    waitUntil { !macroRowShown() }
  }

  @Test
  fun aFieldWithoutMacrosShowsNoRow() = runComposeUiTest {
    page(WRITTEN, FieldMacros.None)

    runOnIdle { focus.requestFocus() }
    awaitFocused()
    waitForIdle()

    assertTrue(!macroRowShown())
  }

  @Test
  fun aChipInsertsItsMacroOverTheSelectionAndKeepsTheFieldFocused() = runComposeUiTest {
    page(WRITTEN)
    runOnIdle { focus.requestFocus() }
    awaitFocused()
    select(TextRange(2, 10))

    onNode(hasContentDescription(INSERT_USER)).performClick()
    waitForIdle()

    assertEquals("A {{user}} at the palace.", text)
    assertEquals(TextRange(10), selection())
    field().assertIsFocused()
  }

  @Test
  fun eachMacroTargetFitsAFingerOnTheRowsBottomAndReachesAboveIt() = runComposeUiTest {
    page(WRITTEN)
    runOnIdle { focus.requestFocus() }
    awaitFocused()
    waitUntil { macroRowShown() }
    val row = onNodeWithTag(MACRO_ROW_TAG).unclippedBounds()
    val least = px(PlatformMinimumTouchTarget)

    listOf(hasContentDescription(INSERT_USER), AllMacros).forEach { button ->
      val name = button.description
      val target = onNode(button).unclippedBounds()
      assertTrue(target.width >= least && target.height >= least, "$name is ${target.size}")
      assertEquals(row.bottom, target.bottom, name)
      assertTrue(target.top < row.top, "$name $target stops at the top of its row $row")
    }
  }

  @Test
  fun aTapInTheReachAboveTheRowInsertsTheChipsMacro() = runComposeUiTest {
    page(WRITTEN)
    runOnIdle { focus.requestFocus() }
    awaitFocused()
    waitUntil { macroRowShown() }

    onNode(hasContentDescription(INSERT_USER)).performTouchInput { click(Offset(centerX, 2f)) }
    waitForIdle()

    assertEquals("$WRITTEN{{user}}", text)
  }

  @Test
  fun closingAllMacrosRestoresFocusAndTheSelectionWithoutInserting() = runComposeUiTest {
    page(WRITTEN)
    runOnIdle { focus.requestFocus() }
    awaitFocused()
    select(TextRange(2, 10))

    onNode(AllMacros).performClick()
    waitUntil { onAllNodes(hasText("Macros")).fetchSemanticsNodes().isNotEmpty() }
    onNode(ClosesAllMacros).performClick()
    awaitFocused()

    assertEquals(WRITTEN, text)
    assertEquals(TextRange(2, 10), selection())
  }

  @Test
  fun aRowInAllMacrosInsertsAtTheCaretAndReturnsToTheField() = runComposeUiTest {
    page(WRITTEN)
    runOnIdle { focus.requestFocus() }
    awaitFocused()
    select(TextRange(2))

    onNode(AllMacros).performClick()
    waitUntil { onAllNodes(hasContentDescription(INSERT_USER)).fetchSemanticsNodes().size > 1 }
    onNode(hasContentDescription(INSERT_USER) and hasAnyAncestor(isDialog()))
      .performClick()
    awaitFocused()

    assertEquals("A {{user}}**ball** at the palace.", text)
    assertEquals(TextRange(10), selection())
  }

  @Test
  fun theShortcutOpensAllMacrosOnTheFirstAndEveryMacroIsReachedWholeInView() = runComposeUiTest {
    page(WRITTEN)
    openAllMacrosByShortcut()
    val reached = mutableSetOf(focusedRow())

    pressOnRow(Key.DirectionUp)
    assertEquals(INSERT_FIRST, focusedRow())
    repeat(FieldMacros.Standard.macros.size) {
      pressOnRow(Key.DirectionDown)
      val row = onNode(FocusedRow).fetchSemanticsNode()
      assertEquals(row.size.toSize(), row.boundsInRoot.size, "${focusedRow()} is cut off")
      reached += focusedRow()
    }

    assertEquals(FieldMacros.Standard.macros.size, reached.size)
    assertEquals(INSERT_LAST, focusedRow())
    pressOnRow(Key.MoveHome)
    assertEquals(INSERT_FIRST, focusedRow())
    pressOnRow(Key.MoveEnd)
    assertEquals(INSERT_LAST, focusedRow())
  }

  @Test
  fun aFieldWithoutMacrosIgnoresTheShortcut() = runComposeUiTest {
    page(WRITTEN, FieldMacros.None)
    runOnIdle { focus.requestFocus() }
    awaitFocused()

    pressShortcut()
    waitForIdle()

    onNode(hasText("Macros")).assertDoesNotExist()
    field().assertIsFocused()
  }

  @Test
  fun enterInsertsTheFocusedMacroOverTheSelectionAndSelectsItsExample() = runComposeUiTest {
    page(WRITTEN)
    openAllMacrosByShortcut(TextRange(2, 10))

    pressOnRow(Key.MoveEnd)
    pressOnRow(Key.Enter)
    awaitFocused()
    onNode(isDialog()).assertDoesNotExist()

    assertEquals("A {{decglobalvar::name}} at the palace.", text)
    assertEquals("name", text.substring(selection().min, selection().max))
  }

  @Test
  fun spaceInsertsTheFocusedMacroAtTheCaret() = runComposeUiTest {
    page(WRITTEN)
    openAllMacrosByShortcut(TextRange(2))

    pressOnRow(Key.Spacebar)
    awaitFocused()
    onNode(isDialog()).assertDoesNotExist()

    assertEquals("A {{char}}**ball** at the palace.", text)
    assertEquals(TextRange(10), selection())
  }

  @Test
  fun escapeInAllMacrosRestoresTheSelectionWithoutInserting() = runComposeUiTest {
    page(WRITTEN)
    openAllMacrosByShortcut(TextRange(2, 10))

    pressOnRow(Key.Escape)
    awaitFocused()
    onNode(isDialog()).assertDoesNotExist()

    assertEquals(WRITTEN, text)
    assertEquals(TextRange(2, 10), selection())
  }

  @Test
  fun escapeRestoresTheSelectionTheFieldCollapsedBehindAllMacros() = runComposeUiTest {
    page(WRITTEN)
    openAllMacrosByShortcut(TextRange(2, 10))
    select(TextRange(10))

    pressOnRow(Key.Escape)
    awaitFocused()
    onNode(isDialog()).assertDoesNotExist()

    assertEquals(WRITTEN, text)
    assertEquals(TextRange(2, 10), selection())
  }

  @Test
  fun enterReplacesTheSelectionTheFieldCollapsedBehindAllMacros() = runComposeUiTest {
    page(WRITTEN)
    openAllMacrosByShortcut(TextRange(2, 10))
    select(TextRange(10))

    pressOnRow(Key.Enter)
    awaitFocused()
    onNode(isDialog()).assertDoesNotExist()

    assertEquals("A {{char}} at the palace.", text)
    assertEquals(TextRange(10), selection())
  }

  @Test
  fun shiftTabFromTheFirstMacroReachesClose() = runComposeUiTest {
    page(WRITTEN)
    openAllMacrosByShortcut()

    onNode(FocusedRow).performKeyInput { withKeyDown(Key.ShiftLeft) { pressKey(Key.Tab) } }

    onNode(ClosesAllMacros).assertIsFocused()
  }

  @Test
  fun openedByPointerAllMacrosFocusesNoRow() = runComposeUiTest {
    page(WRITTEN)
    runOnIdle { focus.requestFocus() }
    awaitFocused()

    onNode(AllMacros).performClick()
    waitUntil { onAllNodes(hasText("Macros")).fetchSemanticsNodes().isNotEmpty() }
    waitForIdle()

    onNode(FocusedRow).assertDoesNotExist()
  }

  @Test
  fun tabAndShiftTabLeaveTheFieldPastTheMacroRowAndTypeNothing() = runComposeUiTest {
    page(WRITTEN)
    listOf(emptyList(), listOf(Key.ShiftLeft)).forEach { held ->
      runOnIdle { focus.requestFocus() }
      awaitFocused()
      waitUntil { macroRowShown() }

      field().performKeyInput { withKeysDown(held) { pressKey(Key.Tab) } }
      waitForIdle()

      field().assertIsNotFocused()
      onNode(isFocused() and hasAnyAncestor(hasTestTag(MACRO_ROW_TAG))).assertDoesNotExist()
      assertEquals(WRITTEN, text)
    }
    onNode(hasContentDescription("Preview $LABEL")).assertIsFocused()
  }

  @Test
  fun previewSitsClearAboveTheField() = runComposeUiTest {
    page(WRITTEN)

    val preview = onNode(hasContentDescription("Preview $LABEL")).unclippedBounds()
    val box = field().unclippedBounds()
    assertTrue(preview.bottom <= box.top, "preview $preview overlaps the field $box")
  }

  @Test
  fun previewIsDisabledUntilTheFieldHasText() = runComposeUiTest {
    page(" \n ")

    onNode(hasContentDescription("Preview $LABEL")).assertIsNotEnabled()
    field().performSemanticsAction(SemanticsActions.SetText) { val _ = it(AnnotatedString(WRITTEN)) }
    onNode(hasContentDescription("Preview $LABEL")).assertIsEnabled()
  }

  @Test
  fun previewShowsTheTextRendered() = runComposeUiTest {
    page(WRITTEN)

    onNode(hasContentDescription("Preview $LABEL")).performClick()

    waitUntil { onAllNodes(hasText("A ball at the palace.")).fetchSemanticsNodes().isNotEmpty() }
    onNodeWithTag(MACRO_ROW_TAG).assertDoesNotExist()
  }
}
