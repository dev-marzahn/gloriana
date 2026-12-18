package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.marzahn.gloriana.logic.chat.Greeting
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.components.GlorianaSheet
import dev.marzahn.gloriana.ui.components.markedDefaultId
import dev.marzahn.gloriana.ui.picker.PickerExit
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.picker_picked
import dev.marzahn.gloriana.ui.resources.start_chat_not_set
import dev.marzahn.gloriana.ui.resources.start_chat_not_set_line
import dev.marzahn.gloriana.ui.testing.text
import dev.marzahn.gloriana.ui.testing.textLayoutOf
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private val PhoneWidth = 412.dp
private val PhoneHeight = 915.dp
private val ExpandedWidth = 900.dp
private val ExpandedHeight = 900.dp
private val OneLineRowHeight = 64.dp
private const val LARGE_FONT_SCALE = 1.3f

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class StartChatSheetTest {
  private val personaId = Uuid.random()
  private val presetId = Uuid.random()
  private val connectionId = Uuid.random()
  private val character = StartCharacter(Uuid.random(), "Ada", listOf("Hello."))
  private val actions = StartChatActions(onPickerOpen = {}, onStart = {}, onCancel = {})

  private fun pickerItems(vararg entries: Pair<Uuid, String>, defaultId: Uuid? = presetId): List<PickerItem> {
    val markedDefaultId = entries.toList().markedDefaultId(
      defaultId,
      Pair<Uuid, String>::first,
      Pair<Uuid, String>::second,
    )
    return entries.map { (id, name) -> PickerItem(id, name, line = null, showDefaultMark = id == markedDefaultId) }
  }

  private fun readyWithPresets(presets: List<PickerItem>, pickedPresetId: Uuid = presetId) = StartChatState.Ready(
    character = character,
    lists = ChoiceLists(
      personas = listOf(PickerItem(personaId, "Wren", line = null, showDefaultMark = true)),
      presets = presets,
      connections = listOf(PickerItem(connectionId, "Home", line = "m · h", showDefaultMark = true)),
    ),
    picks = StartPicks(
      greeting = Greeting.First,
      ids = Picks(personaId = personaId, presetId = pickedPresetId, connectionId = connectionId),
    ),
    starting = false,
    note = null,
    knownNames = emptyMap(),
  )

  @Test
  fun aDefaultPresetNamedDefaultShowsNoDefaultMark() = runComposeUiTest {
    val presets = pickerItems(presetId to "Default", Uuid.random() to "Storyteller")
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Column(Modifier.size(400.dp, 800.dp)) {
          StartChatContent(readyWithPresets(presets), actions)
        }
      }
    }

    val presetRow = onNode(hasClickAction() and hasText("Preset")).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    assertEquals(listOf("Preset", "Default"), presetRow)
  }

  @Test
  fun aDefaultPresetNamedDefaultIgnoringCaseAndWhitespaceShowsNoDefaultMark() = runComposeUiTest {
    val presets = pickerItems(presetId to " default ")
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Column(Modifier.size(400.dp, 800.dp)) {
          StartChatContent(readyWithPresets(presets), actions)
        }
      }
    }

    val presetRow = onNode(hasClickAction() and hasText("Preset")).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    assertEquals(listOf("Preset", " default "), presetRow)
  }

  @Test
  fun aDefaultPresetNamedDefaultKeepsItsMarkWhenAnotherPresetSharesThatName() = runComposeUiTest {
    val presets = pickerItems(presetId to "Default", Uuid.random() to "default")
    setContent {
      GlorianaTheme(WidthClass.Compact) {
        Column(Modifier.size(400.dp, 800.dp)) {
          StartChatContent(readyWithPresets(presets), actions)
        }
      }
    }

    val presetRow = onNode(hasClickAction() and hasText("Preset")).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    assertEquals(listOf("Preset", "Default", "Default"), presetRow)
  }

  @Test
  fun thePickerHidesTheDefaultMarkForASoleDefaultPresetAndKeepsItForDuplicates() {
    val sole = pickerItems(presetId to "Default", Uuid.random() to "Storyteller")
    val duplicated = pickerItems(presetId to "Default", Uuid.random() to "default")

    runComposeUiTest {
      setContent {
        GlorianaTheme(WidthClass.Compact) {
          Column(Modifier.size(400.dp, 800.dp)) {
            ChoicePicker(
              PickerChoices(PickerKind.Preset, sole, currentId = null, Res.string.picker_picked),
              PickerExit.Back,
              onPick = {},
              onExit = {},
            )
          }
        }
      }
      val defaultRow = onNode(hasClickAction() and hasText("Default")).fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
      assertEquals(listOf("Default"), defaultRow)
    }

    runComposeUiTest {
      setContent {
        GlorianaTheme(WidthClass.Compact) {
          Column(Modifier.size(400.dp, 800.dp)) {
            ChoicePicker(
              PickerChoices(PickerKind.Preset, duplicated, currentId = null, Res.string.picker_picked),
              PickerExit.Back,
              onPick = {},
              onExit = {},
            )
          }
        }
      }
      val defaultRow = onNode(hasClickAction() and hasText("Default")).fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
      val duplicateRow = onNode(hasClickAction() and hasText("default")).fetchSemanticsNode()
        .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
      assertEquals(listOf("Default", "Default"), defaultRow)
      assertEquals(listOf("default"), duplicateRow)
    }
  }

  @Test
  fun connectionNoDefaultLineShowsWholeOnPhoneAtFontScale1() =
    assertNoDefaultConnectionLineShowsWhole(fontScale = 1f)

  @Test
  fun connectionNoDefaultLineShowsWholeOnPhoneAtFontScale1Point3() =
    assertNoDefaultConnectionLineShowsWhole(fontScale = LARGE_FONT_SCALE)

  @Test
  fun pickerRowLinesWrapToTwoLinesAndEllipsizePastTheSecond() {
    val twoLineLabel = "Travelling merchant with a brass lantern, a ledger and a satchel of maps"
    val threeLineConnection =
      "very-long-model-identifier-for-roleplay-sessions · https://api.example.invalid/v1/chat/completions/custom/endpoint"
    val state = ready(
      personaLine = twoLineLabel,
      connection = PickerItem(connectionId, "Home", line = threeLineConnection, showDefaultMark = true),
    )

    showSheetOnPhone(state) {
      val personaLayout = textLayoutOf(twoLineLabel)
      assertEquals(2, personaLayout.lineCount)
      assertFalse(personaLayout.hasVisualOverflow)
      val personaRowBounds = onNode(hasClickAction() and hasText("Persona")).getUnclippedBoundsInRoot()
      assertTrue(personaRowBounds.bottom - personaRowBounds.top > OneLineRowHeight)

      val connectionLayout = textLayoutOf(threeLineConnection)
      assertEquals(2, connectionLayout.lineCount)
      assertTrue(connectionLayout.hasVisualOverflow)
      assertEquals(TextOverflow.Ellipsis, connectionLayout.layoutInput.overflow)
    }
  }

  @Test
  fun greetingRowLineStaysOneLineWithEllipsis() {
    val longGreeting =
      "Welcome to the lantern-lit harbour where every captain trades stories before the tide turns at midnight."

    showSheetOnPhone(ready(greetings = listOf(longGreeting, "Another greeting."))) {
      val greetingLayout = textLayoutOf(longGreeting)
      assertEquals(1, greetingLayout.lineCount)
      assertTrue(greetingLayout.hasVisualOverflow)
      assertEquals(TextOverflow.Ellipsis, greetingLayout.layoutInput.overflow)
    }
  }

  @Test
  fun everyPickerRowAlignsTileTopWithKindTopOnPhoneAtFontScale1() =
    assertTopAlignedRowsOnPhone(fontScale = 1f)

  @Test
  fun everyPickerRowAlignsTileTopWithKindTopOnPhoneAtFontScale1Point3() =
    assertTopAlignedRowsOnPhone(fontScale = LARGE_FONT_SCALE)

  @Test
  fun pickerRowValueAndLineUseScreensTypographyColourAndTwoDpGapOnCompact() = assertPickerRowTypographyAndGap(
    PickerRowTypographyCase(
      size = DpSize(PhoneWidth, PhoneHeight),
      density = 1f,
      value = ExpectedTextSize(16.sp, 24.sp),
      line = ExpectedTextSize(12.sp, 16.sp),
    ),
  )

  @Test
  fun pickerRowValueAndLineUseScreensTypographyColourAndTwoDpGapOnExpanded() = assertPickerRowTypographyAndGap(
    PickerRowTypographyCase(
      size = DpSize(ExpandedWidth, ExpandedHeight),
      density = 2f,
      value = ExpectedTextSize(13.sp, 18.sp),
      line = ExpectedTextSize(11.sp, 14.sp),
    ),
  )

  private data class ExpectedTextSize(val fontSize: TextUnit, val lineHeight: TextUnit)

  private data class PickerRowTypographyCase(
    val size: DpSize,
    val density: Float,
    val value: ExpectedTextSize,
    val line: ExpectedTextSize,
  )

  private fun assertPickerRowTypographyAndGap(expected: PickerRowTypographyCase) {
    val noDefaultLine = text(Res.string.start_chat_not_set_line)
    val notSet = text(Res.string.start_chat_not_set)
    val personaLine = "Travelling merchant"
    var expectedMuted = Color.Unspecified

    runSkikoComposeUiTest(
      Size(expected.size.width.value * expected.density, expected.size.height.value * expected.density),
      Density(expected.density, 1f),
    ) {
      setContent {
        GlorianaTheme(WidthClass.of(expected.size.width)) {
          expectedMuted = GlorianaTheme.colors.textMuted
          GlorianaSheet(onDismiss = {}) { StartChatContent(ready(personaLine = personaLine), actions) }
        }
      }
      val valueStyle = textLayoutOf(notSet).layoutInput.style
      assertEquals(expected.value.fontSize, valueStyle.fontSize)
      assertEquals(expected.value.lineHeight, valueStyle.lineHeight)
      assertEquals(FontWeight.Medium, valueStyle.fontWeight)

      val lineStyle = textLayoutOf(noDefaultLine).layoutInput.style
      assertEquals(expected.line.fontSize, lineStyle.fontSize)
      assertEquals(expected.line.lineHeight, lineStyle.lineHeight)
      assertEquals(FontWeight.Normal, lineStyle.fontWeight)
      assertEquals(expectedMuted, lineStyle.color)

      val unsetValueBounds = onNodeWithText(notSet, useUnmergedTree = true).getUnclippedBoundsInRoot()
      val unsetLineBounds = onNodeWithText(noDefaultLine, useUnmergedTree = true).getUnclippedBoundsInRoot()
      assertDpEquals(2.dp, unsetLineBounds.top - unsetValueBounds.bottom)

      val markedValueBounds = onNodeWithText("Wren", useUnmergedTree = true).getUnclippedBoundsInRoot()
      val markedLineBounds = onNodeWithText(personaLine, useUnmergedTree = true).getUnclippedBoundsInRoot()
      assertDpEquals(2.dp, markedLineBounds.top - markedValueBounds.bottom)

      val personaRow = hasClickAction() and hasAnyDescendant(hasText("Persona"))
      val markBounds = onNode(hasText("Default") and hasAnyAncestor(personaRow), useUnmergedTree = true)
        .getUnclippedBoundsInRoot()
      assertEquals(
        ((markedValueBounds.top + markedValueBounds.bottom) / 2).value,
        ((markBounds.top + markBounds.bottom) / 2).value,
        1f,
      )
    }
  }

  @Test
  fun connectionValueUsesSubtleColourWhenUnsetAndTextColourWhenPicked() {
    val notSet = text(Res.string.start_chat_not_set)
    var textSubtle = Color.Unspecified
    var textPrimary = Color.Unspecified

    runSkikoComposeUiTest(Size(PhoneWidth.value, PhoneHeight.value), Density(1f, 1f)) {
      setContent {
        GlorianaTheme(WidthClass.Compact) {
          textSubtle = GlorianaTheme.colors.textSubtle
          textPrimary = GlorianaTheme.colors.text
          GlorianaSheet(onDismiss = {}) { StartChatContent(ready(), actions) }
        }
      }
      assertEquals(textSubtle, textLayoutOf(notSet).layoutInput.style.color)
    }

    showSheetOnPhone(ready(connection = PickerItem(connectionId, "Home", line = "m · h", showDefaultMark = true))) {
      assertEquals(textPrimary, textLayoutOf("Home").layoutInput.style.color)
    }
  }

  @Test
  fun expandedRowsAlignTileTopWithKindTop() {
    val longConnection =
      "very-long-model-identifier-for-roleplay-sessions · https://api.example.invalid/v1/chat/completions/custom/endpoint"
    val state = ready(
      connection = PickerItem(connectionId, "Home", line = longConnection, showDefaultMark = true),
    )

    for (fontScale in listOf(1f, LARGE_FONT_SCALE)) {
      showSheet(ExpandedWidth, ExpandedHeight, state, density = 2f, fontScale = fontScale) {
        assertEquals(2, textLayoutOf(longConnection).lineCount)
        for (kindLabel in listOf("Preset", "Connection")) {
          val bounds = rowBounds(kindLabel)
          assertTrue(bounds.row.height >= OneLineRowHeight)
          assertDpEquals(12.dp, bounds.kind.top - bounds.row.top)
          assertDpEquals(bounds.kind.top, bounds.tile.top)
          assertDpEquals(10.dp, bounds.chevron.top - bounds.tile.top)
        }
      }
    }
  }

  private fun assertTopAlignedRowsOnPhone(fontScale: Float) {
    val firstGreeting = "First hello."
    val oneLineConnection = "m · h"
    val twoLineLabel = "Travelling merchant with a brass lantern, a ledger and a satchel of maps"
    val state = ready(
      personaLine = twoLineLabel,
      connection = PickerItem(connectionId, "Home", line = oneLineConnection, showDefaultMark = true),
      greetings = listOf(firstGreeting, "Alternate hello."),
    )

    showSheetOnPhone(state, fontScale = fontScale) {
      assertEquals(1, textLayoutOf(firstGreeting).lineCount)
      assertEquals(1, textLayoutOf(oneLineConnection).lineCount)
      assertEquals(2, textLayoutOf(twoLineLabel).lineCount)

      for (kindLabel in listOf("Greeting", "Preset", "Connection", "Persona")) {
        val bounds = rowBounds(kindLabel)
        assertTrue(bounds.row.height >= OneLineRowHeight, "$kindLabel shorter than 64 dp at $fontScale")
        assertDpEquals(12.dp, bounds.kind.top - bounds.row.top)
        assertDpEquals(bounds.kind.top, bounds.tile.top)
        assertDpEquals(10.dp, bounds.chevron.top - bounds.tile.top)
        assertDpEquals(12.dp, bounds.kind.left - bounds.tile.right)
        assertDpEquals(8.dp, bounds.row.right - bounds.chevron.right)
      }
    }
  }

  private data class RowPartBounds(
    val row: DpRect,
    val kind: DpRect,
    val tile: DpRect,
    val chevron: DpRect,
  )

  private val DpRect.height: Dp
    get() = bottom - top

  private fun ComposeUiTest.rowBounds(kindLabel: String): RowPartBounds {
    val rowMatcher = hasClickAction() and hasText(kindLabel)
    val unmergedRow = hasClickAction() and hasAnyDescendant(hasText(kindLabel))
    return RowPartBounds(
      row = onNode(rowMatcher).getUnclippedBoundsInRoot(),
      kind = onNodeWithText(kindLabel, useUnmergedTree = true).getUnclippedBoundsInRoot(),
      tile = onNode(hasTestTag(START_ROW_TILE_TAG) and hasAnyAncestor(unmergedRow), useUnmergedTree = true)
        .getUnclippedBoundsInRoot(),
      chevron = onNode(hasTestTag(START_ROW_CHEVRON_TAG) and hasAnyAncestor(unmergedRow), useUnmergedTree = true)
        .getUnclippedBoundsInRoot(),
    )
  }

  private fun assertDpEquals(expected: Dp, actual: Dp) {
    assertEquals(expected.value, actual.value, 0.5f)
  }

  private fun assertNoDefaultConnectionLineShowsWhole(fontScale: Float) {
    val noDefaultLine = text(Res.string.start_chat_not_set_line)

    showSheetOnPhone(ready(), fontScale = fontScale) {
      val layout = textLayoutOf(noDefaultLine)
      assertFalse(layout.hasVisualOverflow, "\"$noDefaultLine\" is cut off at font scale $fontScale")
      assertTrue(layout.lineCount <= 2, "\"$noDefaultLine\" wrapped past 2 lines at font scale $fontScale")
    }
  }

  private fun ready(
    personaLine: String? = null,
    connection: PickerItem? = null,
    greetings: List<String> = listOf("Hello."),
  ) = StartChatState.Ready(
    character = StartCharacter(Uuid.random(), "Ada", greetings),
    lists = ChoiceLists(
      personas = listOf(PickerItem(personaId, "Wren", line = personaLine, showDefaultMark = true)),
      presets = pickerItems(presetId to "Storyteller"),
      connections = listOfNotNull(connection),
    ),
    picks = StartPicks(
      greeting = Greeting.First,
      ids = Picks(personaId = personaId, presetId = presetId, connectionId = connection?.id),
    ),
    starting = false,
    note = null,
    knownNames = emptyMap(),
  )

  private fun showSheetOnPhone(
    ready: StartChatState.Ready,
    fontScale: Float = 1f,
    assertions: ComposeUiTest.() -> Unit,
  ) = showSheet(PhoneWidth, PhoneHeight, ready, density = 1f, fontScale = fontScale, assertions = assertions)

  private fun showSheet(
    width: Dp,
    height: Dp,
    ready: StartChatState.Ready,
    density: Float,
    fontScale: Float,
    assertions: ComposeUiTest.() -> Unit,
  ) = runSkikoComposeUiTest(Size(width.value * density, height.value * density), Density(density, fontScale)) {
    setContent {
      GlorianaTheme(WidthClass.of(width)) {
        GlorianaSheet(onDismiss = {}) { StartChatContent(ready, actions) }
      }
    }
    assertions()
  }
}
