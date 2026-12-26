package dev.marzahn.gloriana.ui.lists

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.storage.ChatSetting
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.create_persona
import dev.marzahn.gloriana.ui.resources.create_preset
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.delete_persona_chats
import dev.marzahn.gloriana.ui.resources.delete_preset_chats
import dev.marzahn.gloriana.ui.resources.delete_title
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.entry_in_chat_title
import dev.marzahn.gloriana.ui.resources.library_kind_personas
import dev.marzahn.gloriana.ui.resources.library_kind_presets
import dev.marzahn.gloriana.ui.resources.make_default
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.persona_default_cant_delete
import dev.marzahn.gloriana.ui.resources.persona_panel_private
import dev.marzahn.gloriana.ui.resources.preset_default_cant_delete
import dev.marzahn.gloriana.ui.resources.snack_deleted
import dev.marzahn.gloriana.ui.resources.snack_made_default_persona
import dev.marzahn.gloriana.ui.resources.snack_made_default_preset
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.outsideDetailHeader
import dev.marzahn.gloriana.ui.testing.tap
import dev.marzahn.gloriana.ui.testing.tapDestination
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L
private const val ROW = "Brisk"
private const val ENTRY = "Main Prompt"
private val COMPACT_WIDTH = 400.dp
private val MEDIUM_WIDTH = 700.dp
private val EXPANDED_WIDTH = 1200.dp
private val WINDOW_HEIGHT = 900.dp

private class RowTexts(
  val madeDefault: StringResource,
  val defaultCantDelete: StringResource,
  val chatsMove: PluralStringResource,
  val addRow: StringResource,
)

private class StoredRecords(
  val created: LiveLibrary.(String) -> Uuid,
  val defaultRow: LiveLibrary.() -> Pair<Uuid, String>,
  val ids: LiveLibrary.() -> Set<Uuid>,
)

private class LibraryRows(
  val kind: StringResource,
  val setting: ChatSetting,
  val texts: RowTexts,
  val records: StoredRecords,
  val pageShown: suspend () -> SemanticsMatcher,
)

private val Presets = LibraryRows(
  kind = Res.string.library_kind_presets,
  setting = ChatSetting.Preset,
  texts = RowTexts(
    madeDefault = Res.string.snack_made_default_preset,
    defaultCantDelete = Res.string.preset_default_cant_delete,
    chatsMove = Res.plurals.delete_preset_chats,
    addRow = Res.string.create_preset,
  ),
  records = StoredRecords(
    created = { createdPreset(it).id },
    defaultRow = { defaultPreset().let { it.id to it.name } },
    ids = { (addedPresets().map { it.id } + defaultPreset().id).toSet() },
  ),
  pageShown = { isToggleable() },
)

private val Personas = LibraryRows(
  kind = Res.string.library_kind_personas,
  setting = ChatSetting.Persona,
  texts = RowTexts(
    madeDefault = Res.string.snack_made_default_persona,
    defaultCantDelete = Res.string.persona_default_cant_delete,
    chatsMove = Res.plurals.delete_persona_chats,
    addRow = Res.string.create_persona,
  ),
  records = StoredRecords(
    created = { createdPersona(it).id },
    defaultRow = { defaultPersona().let { it.id to it.fields.name } },
    ids = { personas().map { it.id }.toSet() },
  ),
  pageShown = { hasText(getString(Res.string.persona_panel_private)) },
)

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class LibraryRowMenusTest {
  private suspend fun ComposeUiTest.openList(library: LiveLibrary, rows: LibraryRows, width: Dp) {
    setContent { library.Show { Box(Modifier.size(width, WINDOW_HEIGHT)) { App() } } }
    tapDestination(Res.string.destination_library)
    tap(hasText(getString(rows.kind)) and hasClickAction())
    waitFor(hasText(ROW) and hasClickAction())
    waitForIdle()
  }

  private suspend fun ComposeUiTest.tap(text: StringResource) = tap(hasText(getString(text)) and hasClickAction())

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private suspend fun rowMenuOf(name: String) =
    hasContentDescription(getString(Res.string.more_for, name)).outsideDetailHeader()

  private suspend fun ComposeUiTest.rowMenu(name: String) = tap(rowMenuOf(name))

  private suspend fun ComposeUiTest.openedPage(library: LiveLibrary, rows: LibraryRows) {
    val _ = rows.records.created(library, ROW)
    openList(library, rows, EXPANDED_WIDTH)
    tap(hasText(ROW) and hasClickAction())
    waitFor(rows.pageShown())
  }

  private fun ComposeUiTest.count(matcher: SemanticsMatcher) = onAllNodes(matcher).fetchSemanticsNodes().size

  private suspend fun ComposeUiTest.menuOffersOnly(vararg items: StringResource) {
    val offered = items.map { getString(it) }
    waitFor(hasText(offered.first()) and hasClickAction())
    val everyItem = offered.map { onAllNodes(hasText(it) and hasClickAction()).fetchSemanticsNodes().size }
    assertEquals(List(offered.size) { 1 }, everyItem)
  }

  private fun makesDefaultFromTheRow(rows: LibraryRows, width: Dp) = runComposeUiTest {
    LiveLibrary.use { library ->
      val brisk = rows.records.created(library, ROW)
      openList(library, rows, width)

      rowMenu(ROW)
      menuOffersOnly(Res.string.make_default, Res.string.delete)
      tap(Res.string.make_default)

      waitFor(hasText(getString(rows.texts.madeDefault, ROW)))
      waitUntil(timeoutMillis = WAIT_MILLIS) { rows.records.defaultRow(library).first == brisk }
      rowMenu(ROW)
      waitFor(hasText(getString(rows.texts.defaultCantDelete)))
      assertTrue(onAllNodes(hasText(getString(Res.string.make_default))).fetchSemanticsNodes().isEmpty())
      onAllNodes(hasText(getString(Res.string.delete)) and hasClickAction()).onFirst().assertIsNotEnabled()
    }
  }

  private fun deletesFromTheRow(rows: LibraryRows, width: Dp) = runComposeUiTest {
    LiveLibrary.use { library ->
      val brisk = rows.records.created(library, ROW)
      library.chatsUsing[rows.setting to brisk] = 2
      val defaultName = rows.records.defaultRow(library).second
      openList(library, rows, width)

      rowMenu(ROW)
      tap(Res.string.delete)
      waitFor(hasText(getString(Res.string.delete_title, ROW)))
      waitFor(hasText(getPluralString(rows.texts.chatsMove, 2, 2, defaultName)))
      tap(Res.string.delete)

      waitFor(hasText(getString(Res.string.snack_deleted, ROW)))
      waitUntil(timeoutMillis = WAIT_MILLIS) { brisk !in rows.records.ids(library) }
      waitFor(hasText(getString(rows.texts.addRow)) and isFocused())
    }
  }

  private fun opensThePageFromTheRestOfTheRow(rows: LibraryRows, width: Dp) = runComposeUiTest {
    LiveLibrary.use { library ->
      val _ = rows.records.created(library, ROW)
      openList(library, rows, width)

      assertTrue(onAllNodes(rows.pageShown()).fetchSemanticsNodes().isEmpty())
      tap(hasText(ROW) and hasClickAction())

      waitFor(rows.pageShown())
    }
  }

  @Test
  fun deletingFromTheRowWhileItsPageIsInTheDetailPaneAsksOnce() = runComposeUiTest {
    LiveLibrary.use { library ->
      openedPage(library, Presets)

      rowMenu(ROW)
      tap(Res.string.delete)

      val question = hasText(getString(Res.string.delete_title, ROW))
      waitFor(question)
      waitForIdle()
      assertEquals(1, count(question))
    }
  }

  @Test
  fun aPresetRowAsksToDeleteWhileAnEntryPageOfItFillsTheDetailPane() = runComposeUiTest {
    LiveLibrary.use { library ->
      openedPage(library, Presets)
      tap(hasText(ENTRY) and hasClickAction())
      waitFor(hasText(getString(Res.string.entry_in_chat_title)))

      rowMenu(ROW)
      tap(Res.string.delete)

      waitFor(hasText(getString(Res.string.delete_title, ROW)))
    }
  }

  @Test
  fun aPersonaRowKeepsItsMenuWhileItsPageHasChanges() = runComposeUiTest {
    LiveLibrary.use { library ->
      openedPage(library, Personas)
      val rowMenu = rowMenuOf(ROW)
      waitFor(rowMenu)

      onAllNodes(hasSetTextAction())[1].performTextReplacement("Changed")

      waitFor(hasText("Changed"))
      assertEquals(1, count(rowMenu))
    }
  }

  @Test
  fun aPresetRowMakesItTheDefaultOnCompactWidth() = makesDefaultFromTheRow(Presets, COMPACT_WIDTH)

  @Test
  fun aPresetRowMakesItTheDefaultOnMediumWidth() = makesDefaultFromTheRow(Presets, MEDIUM_WIDTH)

  @Test
  fun aPresetRowMakesItTheDefaultOnExpandedWidth() = makesDefaultFromTheRow(Presets, EXPANDED_WIDTH)

  @Test
  fun aPresetRowDeletesThroughTheSameQuestionOnCompactWidth() = deletesFromTheRow(Presets, COMPACT_WIDTH)

  @Test
  fun aPresetRowDeletesThroughTheSameQuestionOnMediumWidth() = deletesFromTheRow(Presets, MEDIUM_WIDTH)

  @Test
  fun aPresetRowDeletesThroughTheSameQuestionOnExpandedWidth() = deletesFromTheRow(Presets, EXPANDED_WIDTH)

  @Test
  fun aPresetRowStillOpensItsPageOnCompactWidth() = opensThePageFromTheRestOfTheRow(Presets, COMPACT_WIDTH)

  @Test
  fun aPresetRowStillOpensItsPageOnMediumWidth() = opensThePageFromTheRestOfTheRow(Presets, MEDIUM_WIDTH)

  @Test
  fun aPresetRowStillOpensItsPageOnExpandedWidth() = opensThePageFromTheRestOfTheRow(Presets, EXPANDED_WIDTH)

  @Test
  fun aPersonaRowMakesItTheDefaultOnCompactWidth() = makesDefaultFromTheRow(Personas, COMPACT_WIDTH)

  @Test
  fun aPersonaRowMakesItTheDefaultOnMediumWidth() = makesDefaultFromTheRow(Personas, MEDIUM_WIDTH)

  @Test
  fun aPersonaRowMakesItTheDefaultOnExpandedWidth() = makesDefaultFromTheRow(Personas, EXPANDED_WIDTH)

  @Test
  fun aPersonaRowDeletesThroughTheSameQuestionOnCompactWidth() = deletesFromTheRow(Personas, COMPACT_WIDTH)

  @Test
  fun aPersonaRowDeletesThroughTheSameQuestionOnMediumWidth() = deletesFromTheRow(Personas, MEDIUM_WIDTH)

  @Test
  fun aPersonaRowDeletesThroughTheSameQuestionOnExpandedWidth() = deletesFromTheRow(Personas, EXPANDED_WIDTH)

  @Test
  fun aPersonaRowStillOpensItsPageOnCompactWidth() = opensThePageFromTheRestOfTheRow(Personas, COMPACT_WIDTH)

  @Test
  fun aPersonaRowStillOpensItsPageOnMediumWidth() = opensThePageFromTheRestOfTheRow(Personas, MEDIUM_WIDTH)

  @Test
  fun aPersonaRowStillOpensItsPageOnExpandedWidth() = opensThePageFromTheRestOfTheRow(Personas, EXPANDED_WIDTH)
}
