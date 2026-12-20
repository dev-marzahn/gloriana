package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import dev.marzahn.elizabeth.ElizabethTokens
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.components.BarLine
import dev.marzahn.gloriana.ui.components.CaretClearance
import dev.marzahn.gloriana.ui.components.DetailPage
import dev.marzahn.gloriana.ui.components.DockedBarReach
import dev.marzahn.gloriana.ui.components.LabelledField
import dev.marzahn.gloriana.ui.components.PageBack
import dev.marzahn.gloriana.ui.components.WindowFocusHost
import dev.marzahn.gloriana.ui.navigation.LocalSafeArea
import dev.marzahn.gloriana.ui.lists.ScrollViewport
import dev.marzahn.gloriana.ui.lists.rememberScrollViewport
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private const val LABEL = "Scenario"
private const val WRITTEN = "A **ball** at the palace."
private const val INSERT_USER = "Insert user, Your Persona's name"
private val LongText = (1..120).joinToString("\n") { "Line $it of the scenario." }

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class LongTextFieldTest {
  private var text by mutableStateOf("")
  private lateinit var viewport: ScrollViewport
  private lateinit var focusManager: FocusManager
  private val focus = FocusRequester()

  private fun ComposeUiTest.page(initial: String, macros: FieldMacros = FieldMacros.Standard) {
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
                LabelledField(LABEL) { LongTextField(LABEL, text, { text = it }, focus = focus, macros = macros) }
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
    waitUntil { onAllNodes(isFocused() and hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }

  private fun ComposeUiTest.select(range: TextRange) {
    field().performSemanticsAction(SemanticsActions.SetSelection) { it(range.start, range.end, false) }
  }

  private fun ComposeUiTest.px(dp: Dp): Float = with(density) { dp.toPx() }

  private fun SemanticsNodeInteraction.unclippedBounds(): Rect =
    fetchSemanticsNode().let { Rect(it.positionInRoot, it.size.toSize()) }

  private fun ComposeUiTest.caretBottomInRoot(): Float {
    val node = field().fetchSemanticsNode()
    val layouts = mutableListOf<TextLayoutResult>()
    node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
    val layout = layouts.single()
    val textTop = node.size.height - px(ElizabethTokens.space8) - layout.size.height
    return node.positionInRoot.y + textTop + layout.getCursorRect(selection().end).bottom
  }

  private fun ComposeUiTest.macroRowShown() = onAllNodes(hasTestTag(MACRO_ROW_TAG)).fetchSemanticsNodes().isNotEmpty()

  @Test
  fun theFieldShowsTheTextAsWrittenAndEditsIt() = runComposeUiTest {
    page(WRITTEN)

    field().assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString(WRITTEN)))
    field().performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString("Rewritten.")) }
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

    val barTop = onNodeWithTag(MACRO_ROW_TAG).unclippedBounds().top - px(BarLine)
    assertEquals(barTop - px(CaretClearance), caretBottomInRoot(), absoluteTolerance = 1f)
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
  fun eachMacroTargetIsAtLeast48SquareOnTheRowsBottomAndReachesAboveIt() = runComposeUiTest {
    page(WRITTEN)
    runOnIdle { focus.requestFocus() }
    awaitFocused()
    waitUntil { macroRowShown() }
    val row = onNodeWithTag(MACRO_ROW_TAG).unclippedBounds()
    val reach = px(DockedBarReach)

    listOf(INSERT_USER, "All macros").forEach { name ->
      val target = onNode(hasContentDescription(name)).unclippedBounds()
      assertTrue(target.width >= px(48.dp) && target.height >= px(48.dp), "$name is ${target.size}")
      assertEquals(row.bottom, target.bottom, name)
      assertEquals(row.top - reach, target.top, name)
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

    onNode(hasContentDescription("All macros")).performClick()
    waitUntil { onAllNodes(hasText("Macros")).fetchSemanticsNodes().isNotEmpty() }
    onNode(hasContentDescription("Back") or hasContentDescription("Close")).performClick()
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

    onNode(hasContentDescription("All macros")).performClick()
    waitUntil { onAllNodes(hasContentDescription(INSERT_USER)).fetchSemanticsNodes().size > 1 }
    onNode(hasContentDescription(INSERT_USER) and hasAnyAncestor(hasScrollToIndexAction()))
      .performClick()
    awaitFocused()

    assertEquals("A {{user}}**ball** at the palace.", text)
    assertEquals(TextRange(10), selection())
  }

  @Test
  fun previewIsDisabledUntilTheFieldHasText() = runComposeUiTest {
    page(" \n ")

    onNode(hasContentDescription("Preview $LABEL")).assertIsNotEnabled()
    field().performSemanticsAction(SemanticsActions.SetText) { it(AnnotatedString(WRITTEN)) }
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
