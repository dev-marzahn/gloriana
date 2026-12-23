package dev.marzahn.gloriana.ui.settings.shortcuts

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButton
import dev.marzahn.gloriana.logic.shortcuts.ShortcutButtons
import dev.marzahn.gloriana.logic.shortcuts.ShortcutFields
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.navigation.QuitRequests
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.changes_not_saved
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.create_shortcut_button
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.done
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.move_down
import dev.marzahn.gloriana.ui.resources.quit_name_new_shortcut_button
import dev.marzahn.gloriana.ui.resources.reorder_kind
import dev.marzahn.gloriana.ui.resources.reorder_move_row
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.shortcut_buttons
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_count
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_empty
import dev.marzahn.gloriana.ui.resources.shortcut_buttons_none
import dev.marzahn.gloriana.ui.resources.shortcut_delete_text
import dev.marzahn.gloriana.ui.resources.shortcut_refused_empty_label
import dev.marzahn.gloriana.ui.resources.shortcut_refused_empty_text
import dev.marzahn.gloriana.ui.resources.snack_deleted
import dev.marzahn.gloriana.ui.resources.snack_saved
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.hasUnheardCopy
import dev.marzahn.gloriana.ui.testing.inDetailHeader
import dev.marzahn.gloriana.ui.testing.outsideDetailHeader
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L
private val EXPANDED_WIDTH = 1200.dp
private val COMPACT_WIDTH = 400.dp
private val WINDOW_HEIGHT = 900.dp

private const val LABEL_FIELD = 0
private const val TEXT_FIELD = 1

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ShortcutScreensTest {
  private val LiveLibrary.shortcuts: ShortcutButtons get() = koin.get()

  private fun LiveLibrary.stored(): List<ShortcutButton> = runBlocking { shortcuts.buttons.first() }

  private fun LiveLibrary.created(label: String, text: String, caretOffset: Int? = null): ShortcutButton =
    runBlocking {
      val id = UuidV7IdFactory.newId()
      val fields = ShortcutFields(label, text, caretOffset)
      shortcuts.create(id, fields)
      ShortcutButton(id, fields)
    }

  private suspend fun ComposeUiTest.openShortcutButtons(library: LiveLibrary, width: Dp = EXPANDED_WIDTH) {
    setContent { library.Show { Box(Modifier.size(width, WINDOW_HEIGHT)) { App() } } }
    val destination = getString(Res.string.destination_settings)
    tap((hasText(destination) or hasContentDescription(destination)) and hasClickAction())
    val row = hasText(getString(Res.string.shortcut_buttons)) and hasClickAction()
    waitFor(hasScrollToNodeAction())
    onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(row)
    tap(row)
    waitForIdle()
  }

  private suspend fun ComposeUiTest.tap(text: StringResource) = tap(hasText(getString(text)) and hasClickAction())

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performClick()
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.type(field: Int, text: String) {
    waitFor(hasSetTextAction())
    onAllNodes(hasSetTextAction())[field].performTextReplacement(text)
  }

  @Test
  fun theSettingsRowCountsTheButtons() = runComposeUiTest {
    LiveLibrary.use { library ->
      setContent { library.Show { Box(Modifier.size(EXPANDED_WIDTH, WINDOW_HEIGHT)) { App() } } }
      val destination = getString(Res.string.destination_settings)
      tap(hasText(destination) or hasContentDescription(destination))
      waitFor(hasText(getString(Res.string.shortcut_buttons_none), substring = true))

      library.created("Scene break", "* * *")

      waitFor(hasText(getPluralString(Res.plurals.shortcut_buttons_count, 1, 1), substring = true))
    }
  }

  @Test
  fun anEmptyListOffersToCreateOne() = runComposeUiTest {
    LiveLibrary.use { library ->
      openShortcutButtons(library)

      waitFor(hasText(getString(Res.string.shortcut_buttons_empty)))
    }
  }

  @Test
  fun aNewButtonIsSavedAndListed() = runComposeUiTest {
    LiveLibrary.use { library ->
      openShortcutButtons(library)
      tap(Res.string.create)
      type(LABEL_FIELD, "Scene break")
      type(TEXT_FIELD, "\n* * *\n")
      tap(Res.string.save)

      waitFor(hasText(getString(Res.string.snack_saved, "Scene break")))
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.stored().isNotEmpty() }
      assertEquals(listOf(ShortcutFields("Scene break", "\n* * *\n")), library.stored().map { it.fields })
    }
  }

  @Test
  fun theListShowsEachLabelWithItsTextOnOneLine() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.created("Scene break", "\n* * *\n")
      library.created("Ooc", "(OOC:\n  )")
      openShortcutButtons(library)

      waitFor(hasText("Scene break"))
      waitFor(hasText("* * *"))
      waitFor(hasText("(OOC: )"))
      onNode(hasContentDescription(getString(Res.string.create_shortcut_button)) and hasClickAction())
        .assertIsDisplayed()
        .assert(hasUnheardCopy(getString(Res.string.create)))
      onAllNodes(hasUnheardCopy(getString(Res.string.add))).assertCountEquals(0)
    }
  }

  @Test
  fun aNewButtonCannotBeSavedUntilSomethingIsTyped() = runComposeUiTest {
    LiveLibrary.use { library ->
      openShortcutButtons(library, COMPACT_WIDTH)
      tap(Res.string.create)
      val save = hasText(getString(Res.string.save)) and hasClickAction()
      waitFor(save)
      onNode(save).assertIsNotEnabled()

      type(LABEL_FIELD, " ")
      onNode(save).assertIsNotEnabled()

      type(LABEL_FIELD, "Scene break")
      onNode(save).assertIsEnabled()
    }
  }

  @Test
  fun aButtonWithoutLabelOrTextIsRefused() = runComposeUiTest {
    LiveLibrary.use { library ->
      openShortcutButtons(library, COMPACT_WIDTH)
      tap(Res.string.create)
      type(TEXT_FIELD, "* * *")
      tap(Res.string.save)
      waitFor(hasText(getString(Res.string.shortcut_refused_empty_label), substring = true))

      type(LABEL_FIELD, "Scene break")
      type(TEXT_FIELD, "")
      tap(Res.string.save)
      waitFor(hasText(getString(Res.string.shortcut_refused_empty_text), substring = true))
      assertEquals(emptyList(), library.stored())
    }
  }

  @Test
  fun anEditIsSaved() = runComposeUiTest {
    LiveLibrary.use { library ->
      val button = library.created("Scene break", "* * *")
      openShortcutButtons(library)
      tap(hasText("Scene break") and hasClickAction())
      waitFor(hasContentDescription(getString(Res.string.more_for, "Scene break")).inDetailHeader())
      type(LABEL_FIELD, "Break")
      tap(Res.string.save)

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.stored().single().fields.label == "Break" }
      assertEquals(button.id, library.stored().single().id)
    }
  }

  @Test
  fun aButtonIsDeletedFromItsRow() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.created("Scene break", "* * *")
      library.created("Ooc", "(OOC: )")
      openShortcutButtons(library)
      tap(hasContentDescription(getString(Res.string.more_for, "Scene break")).outsideDetailHeader())
      tap(Res.string.delete)
      waitFor(hasText(getString(Res.string.shortcut_delete_text)))
      tap(Res.string.delete)

      waitFor(hasText(getString(Res.string.snack_deleted, "Scene break")))
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.stored().map { it.fields.label } == listOf("Ooc") }
    }
  }

  @Test
  fun quittingNamesAnUnlabelledNewButton() = runComposeUiTest {
    LiveLibrary.use { library ->
      openShortcutButtons(library)
      tap(Res.string.create)
      type(TEXT_FIELD, "* * *")
      waitFor(hasText("* * *") and hasSetTextAction())

      library.koin.get<QuitRequests>().request(quit = {})

      val name = getString(Res.string.quit_name_new_shortcut_button)
      waitFor(hasText(getString(Res.string.changes_not_saved, name)))
    }
  }

  @Test
  fun buttonsSurviveARestart() = runComposeUiTest {
    LiveLibrary.use { library ->
      val button = library.created("Scene break", "* * *")
      library.restart()

      assertEquals(listOf(button), library.stored())
    }
  }

  @Test
  fun savingStoresTheTextFieldCaretAndReopeningPlacesItThere() = runComposeUiTest {
    LiveLibrary.use { library ->
      openShortcutButtons(library)
      tap(Res.string.create)
      type(LABEL_FIELD, "OOC")
      type(TEXT_FIELD, "(OOC: )")
      onAllNodes(hasSetTextAction())[TEXT_FIELD].performSemanticsAction(SemanticsActions.SetSelection) {
        val _ = it(6, 6, false)
      }
      waitForIdle()
      tap(Res.string.save)

      waitFor(hasText(getString(Res.string.snack_saved, "OOC")))
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.stored().singleOrNull()?.fields?.caretOffset == 6 }
      assertEquals(6, library.stored().single().fields.caretOffset)
      val selection = onAllNodes(hasSetTextAction())[TEXT_FIELD].fetchSemanticsNode()
        .config[SemanticsProperties.TextSelectionRange]
      assertEquals(TextRange(6), selection)
    }
  }

  @Test
  fun openingAStoredButtonPlacesTheTextCaretAtItsStoredOffset() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.created("Stars", "🌙🌟!", caretOffset = 1)
      openShortcutButtons(library)
      tap(hasText("Stars") and hasClickAction())
      waitFor(hasContentDescription(getString(Res.string.more_for, "Stars")).inDetailHeader())

      val selection = onAllNodes(hasSetTextAction())[TEXT_FIELD].fetchSemanticsNode()
        .config[SemanticsProperties.TextSelectionRange]
      assertEquals(TextRange(2), selection)
    }
  }

  @Test
  fun longPressingAShortcutRowInReorderModeMovesItAndOpensNothing() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.created("First", "One")
      library.created("Second", "Two")
      openShortcutButtons(library, COMPACT_WIDTH)
      waitFor(hasText("First"))

      tap(hasContentDescription(getString(Res.string.reorder_kind, getString(Res.string.shortcut_buttons))))
      waitFor(hasText(getString(Res.string.done)) and hasClickAction())
      waitFor(hasContentDescription(getString(Res.string.reorder_move_row, "First")))
      assertTrue(onAllNodes(hasText("First") and hasClickAction()).fetchSemanticsNodes().isEmpty())

      val firstRow = onAllNodes(hasText("First")).onFirst()
      val pitch = onAllNodes(hasText("Second")).onFirst().fetchSemanticsNode().boundsInRoot.top -
        firstRow.fetchSemanticsNode().boundsInRoot.top
      firstRow.performTouchInput {
        down(center)
        advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100L)
        repeat(10) { moveBy(Offset(0f, pitch * 1.4f / 10f)) }
        up()
      }

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.stored().map { it.fields.label } == listOf("Second", "First") }

      val movable = hasContentDescription(getString(Res.string.reorder_move_row, "Second")) and
        SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions)
      onAllNodes(movable).onFirst().performCustomAccessibilityActionWithLabel(getString(Res.string.move_down))
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.stored().map { it.fields.label } == listOf("First", "Second") }
    }
  }
}
