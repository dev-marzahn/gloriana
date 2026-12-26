package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.lists.ScrollViewport
import dev.marzahn.gloriana.ui.lists.rememberScrollViewport
import dev.marzahn.gloriana.ui.navigation.LocalSafeArea
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

private const val FIELD = "field-with-its-label"
private const val SWITCH = "switch"
private const val LONG_HINT =
  "A hint long enough to take more lines than the control beside it, so the row stands taller than the control alone."
private const val PAST_EVERY_LINE = 1000f
private val PhoneWidth = 400.dp
private val WholePage = 800.dp
private val AboveTheKeyboard = 400.dp
private val FocusedField = isFocused() and hasSetTextAction()
private val TallText = (1..60).joinToString("\n") { "Line $it" }

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class FieldInViewTest {
  private val focus = FocusRequester()
  private val placement = TextPlacement()
  private val insideScroll = ScrollInsideTheField()
  private lateinit var focusManager: FocusManager
  private lateinit var root: LayoutCoordinates
  private lateinit var viewport: ScrollViewport
  private var text by mutableStateOf("")
  private var error: String? by mutableStateOf(null)
  private var pageHeight by mutableStateOf(WholePage)

  private fun ComposeUiTest.page(
    above: Dp,
    initial: String = "",
    actions: PinnedActions? = null,
    mostLines: Int = Int.MAX_VALUE,
  ) {
    text = initial
    page(above, actions) {
      focusManager = LocalFocusManager.current
      LabelledField(
        "Base URL",
        Modifier.testTag(FIELD).nestedScroll(insideScroll),
        hint = AnnotatedString("The address of the server."),
        error = error,
      ) {
        GlorianaTextField(
          rememberFieldText(text, { text = it }),
          Modifier.fillMaxWidth().focusRequester(focus),
          singleLine = false,
          maxLines = mostLines,
          placement = placement,
        )
      }
    }
  }

  private fun ComposeUiTest.page(above: Dp, actions: PinnedActions? = null, content: @Composable () -> Unit) {
    setContent {
      CompositionLocalProvider(LocalSafeArea provides WindowInsets(0)) {
        GlorianaTheme(WidthClass.of(PhoneWidth)) {
          Box(Modifier.size(PhoneWidth, pageHeight).onPlaced { root = it.findRootCoordinates() }) {
            viewport = rememberScrollViewport()
            DetailPage(PageBack("Back", onBack = {}), viewport = viewport, pinnedActions = actions) {
              Spacer(Modifier.height(above))
              content()
              Spacer(Modifier.height(1200.dp))
            }
          }
        }
      }
    }
  }

  private fun ComposeUiTest.focusTheField() {
    runOnIdle { focus.requestFocus() }
    waitUntil { onAllNodes(FocusedField).fetchSemanticsNodes().isNotEmpty() }
    waitForIdle()
  }

  private fun ComposeUiTest.scrollTo(position: Int) {
    runBlocking { viewport.scroll.scrollTo(position) }
    waitForIdle()
  }

  private fun ComposeUiTest.wheelInsideTheField(lines: Float) {
    val pageAt = viewport.scroll.value
    insideScroll.startAgain()
    onNode(FocusedField).performMouseInput {
      moveTo(center)
      scroll(lines)
    }
    waitForIdle()
    scrollTo(pageAt)
  }

  private fun ComposeUiTest.caretsLine(): Rect {
    val caret = onNode(FocusedField).fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange].end
    return checkNotNull(placement.caretIn(root, caret))
  }

  private fun SemanticsNodeInteraction.whole(): Rect =
    fetchSemanticsNode().let { Rect(it.positionInRoot, it.size.toSize()) }

  private fun ComposeUiTest.assertWhole(node: SemanticsNodeInteraction = onNodeWithTag(FIELD)) {
    assertEquals(node.whole(), node.fetchSemanticsNode().boundsInRoot)
  }

  @Test
  fun focusBringsTheLabelAndTheHintIntoViewWithTheField() = runComposeUiTest {
    page(above = 1000.dp)

    focusTheField()

    assertWhole()
  }

  @Test
  fun theFieldComesBackIntoViewWhenTheKeyboardTakesItsRoom() = runComposeUiTest {
    page(above = 500.dp)
    focusTheField()

    pageHeight = AboveTheKeyboard
    waitForIdle()

    assertWhole()
  }

  @Test
  fun anErrorThatAppearsAndThenGrowsWhileFocusedIsVisible() = runComposeUiTest {
    page(above = 1000.dp)
    focusTheField()

    error = "Enter a URL."
    waitForIdle()
    assertWhole()

    error = "Enter a URL that starts with http or https. ".repeat(4)
    waitForIdle()
    assertWhole()
  }

  @Test
  fun aFieldAboveThePageStopsBelowThePinnedActions() = runComposeUiTest {
    page(above = 300.dp, actions = PinnedActions { GlorianaButton("Save", onClick = {}) })
    scrollTo(1200)

    focusTheField()

    val actions = onNodeWithTag(DETAIL_PINNED_ACTIONS_TAG).fetchSemanticsNode().boundsInRoot
    val field = onNodeWithTag(FIELD).whole()
    assertTrue(field.top >= actions.bottom, "$field is under $actions")
    assertWhole()
  }

  @Test
  fun typingInAWholeFieldDoesNotMoveThePage() = runComposeUiTest {
    page(above = 1000.dp)
    focusTheField()
    scrollTo(viewport.scroll.value + 100)
    val scrolled = viewport.scroll.value

    onNode(FocusedField).performTextInput("https")
    waitForIdle()

    assertEquals("https", text)
    assertEquals(scrolled, viewport.scroll.value)
  }

  @Test
  fun aScrollAwayStaysUntilTheFieldGrows() = runComposeUiTest {
    page(above = 1000.dp)
    focusTheField()
    scrollTo(0)

    assertEquals(0, viewport.scroll.value)

    error = "Enter a URL."
    waitForIdle()

    assertNotEquals(0, viewport.scroll.value)
    assertWhole()
  }

  @Test
  fun aNumberFieldInASettingRowComesIntoViewWithItsTitleAndHint() = runComposeUiTest {
    page(above = 1000.dp) {
      SettingRow("Seed", AnnotatedString(LONG_HINT), error = null, modifier = Modifier.testTag(FIELD)) {
        GlorianaTextField(text, { text = it }, Modifier.width(120.dp).focusRequester(focus))
      }
    }

    focusTheField()

    assertWhole()
  }

  @Test
  fun aSlidersAmountBoxComesIntoViewWithItsLabelAndHint() = runComposeUiTest {
    page(above = 1000.dp) {
      GlorianaSlider(
        name = "Top K",
        hint = LONG_HINT,
        amount = SliderAmount(text, value = null, lastValid = null),
        scale = SliderScale(0.0..200.0, SliderStep.Whole),
        rangeText = "0 to 200",
        shown = { it.toString() },
        onType = { text = it },
        onChange = {},
        amountModifier = Modifier.focusRequester(focus),
      )
    }

    focusTheField()

    assertWhole(onNodeWithText("Top K", useUnmergedTree = true))
    assertWhole(onNodeWithText(LONG_HINT, useUnmergedTree = true))
    assertWhole(onNodeWithTag(SLIDER_VALUE_BOX_TAG, useUnmergedTree = true))
  }

  @Test
  fun aFocusedSwitchDoesNotBringItsRowBackAfterAScrollAway() = runComposeUiTest {
    page(above = 1000.dp) {
      SettingRow("Stream", AnnotatedString(LONG_HINT), error) {
        GlorianaSwitch(checked = true, onCheckedChange = {}, Modifier.testTag(SWITCH).focusRequester(focus))
      }
    }
    runOnIdle { focus.requestFocus() }
    onNodeWithTag(SWITCH).assertIsFocused()
    scrollTo(0)

    error = "Turn this off for this provider. ".repeat(8)
    waitForIdle()

    assertEquals(0, viewport.scroll.value)
  }

  @Test
  fun aFieldTallerThanTheRoomKeepsTheCaretInView() = runComposeUiTest {
    page(above = 500.dp, initial = TallText)
    focusTheField()

    pageHeight = AboveTheKeyboard
    waitForIdle()

    val line = caretsLine()
    val room = onNode(hasScrollAction() and hasAnyDescendant(hasTestTag(FIELD))).fetchSemanticsNode().boundsInRoot
    assertTrue(line.top >= room.top && line.bottom <= room.bottom, "the caret's line $line is not inside $room")
  }

  @Test
  fun aFieldFocusedAgainWithItsCaretScrolledOutInsideItIsStillWhole() = runComposeUiTest {
    pageHeight = AboveTheKeyboard
    page(above = 500.dp, initial = TallText, mostLines = 5)
    focusTheField()
    wheelInsideTheField(PAST_EVERY_LINE)
    wheelInsideTheField(-PAST_EVERY_LINE)
    val fieldHeight = onNode(FocusedField).fetchSemanticsNode().size.height
    assertTrue(insideScroll.lastDistance > fieldHeight, "the caret's line is still inside the field")
    runOnIdle { focusManager.clearFocus() }
    waitUntil { onAllNodes(FocusedField).fetchSemanticsNodes().isEmpty() }

    focusTheField()

    assertWhole()
  }
}

private class ScrollInsideTheField : NestedScrollConnection {
  var lastDistance = 0f
    private set

  fun startAgain() {
    lastDistance = 0f
  }

  override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
    lastDistance += consumed.y
    return Offset.Zero
  }
}
