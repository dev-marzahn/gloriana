package dev.marzahn.gloriana.ui.lorebooks

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.remember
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
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInput
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.lorebook.LorebookWritePoint
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.changes_not_saved
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.create_lorebook
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.delete_failed
import dev.marzahn.gloriana.ui.resources.deleting
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.discard
import dev.marzahn.gloriana.ui.resources.discard_lorebook_title
import dev.marzahn.gloriana.ui.resources.discard_new_lorebook
import dev.marzahn.gloriana.ui.resources.discard_new_lorebook_unnamed
import dev.marzahn.gloriana.ui.resources.discard_title
import dev.marzahn.gloriana.ui.resources.export
import dev.marzahn.gloriana.ui.resources.library_kind_lorebooks
import dev.marzahn.gloriana.ui.resources.lorebook_add_entry
import dev.marzahn.gloriana.ui.resources.lorebook_entry_new
import dev.marzahn.gloriana.ui.resources.lorebook_entry_unnamed
import dev.marzahn.gloriana.ui.resources.lorebooks_empty
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.new_lorebook
import dev.marzahn.gloriana.ui.resources.not_saved
import dev.marzahn.gloriana.ui.resources.not_saved_detail
import dev.marzahn.gloriana.ui.resources.not_saved_yet
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.save_changes_first
import dev.marzahn.gloriana.ui.resources.saving
import dev.marzahn.gloriana.ui.resources.snack_deleted
import dev.marzahn.gloriana.ui.resources.snack_saved
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.inDetailHeader
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private val PHONE = 400.dp
private val EXPANDED = 1200.dp
private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
class LorebookPageFlowsTest {
  private class BackInput : NavigationEventInput() {
    fun back() = dispatchOnBackCompleted()
  }

  private val backInput = BackInput()

  private val harbor = Lorebook(
    Uuid.random(),
    "Old Harbor",
    global = false,
    entries = listOf(
      LorebookEntry(Uuid.random(), LorebookEntryFields(keys = listOf("tides"), comment = "Tides")),
      LorebookEntry(
        Uuid.random(),
        LorebookEntryFields(keys = listOf("docks"), position = EntryPosition.AfterCharacter),
      ),
    ),
  )

  private fun text(key: StringResource, vararg args: Any) = runBlocking { getString(key, *args) }

  private fun LiveLibrary.stored(lorebook: Lorebook) =
    assertIs<LorebookSaveResult.Saved>(runBlocking { koin.get<LorebookRepository>().create(lorebook) })

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performClick()
  }

  private fun ComposeUiTest.tapOnPage(key: StringResource) {
    val matcher = hasText(text(key)) and hasClickAction()
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performScrollTo().performClick()
  }

  private fun ComposeUiTest.tap(key: StringResource) = tap(hasText(text(key)) and hasClickAction())

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.waitForNone(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
  }

  private fun ComposeUiTest.none(matcher: SemanticsMatcher) =
    assertTrue(onAllNodes(matcher).fetchSemanticsNodes().isEmpty())

  private fun ComposeUiTest.openLorebooks(library: LiveLibrary, width: Dp = PHONE) {
    setContent {
      val dispatcher = checkNotNull(LocalNavigationEventDispatcherOwner.current).navigationEventDispatcher
      remember { dispatcher.addInput(backInput) }
      library.Show { Box(Modifier.size(width, 900.dp)) { App() } }
    }
    val destination = text(Res.string.destination_library)
    tap((hasText(destination) or hasContentDescription(destination)) and hasClickAction())
    tap(hasText(text(Res.string.library_kind_lorebooks)) and hasClickAction())
  }

  private fun ComposeUiTest.openHarbor(library: LiveLibrary, width: Dp = PHONE) {
    library.stored(harbor)
    openLorebooks(library, width)
    tap(hasText("Old Harbor") and hasClickAction())
    waitFor(pageMenu())
  }

  private fun pageMenu(name: String = "Old Harbor") = hasContentDescription(text(Res.string.more_for, name))

  private fun ComposeUiTest.openPageMenu() {
    waitFor(pageMenu().inDetailHeader())
    onNode(pageMenu().inDetailHeader()).performClick()
  }

  private fun ComposeUiTest.typeName(name: String) {
    waitFor(hasSetTextAction())
    onAllNodes(hasSetTextAction())[0].performTextReplacement(name)
  }

  private fun ComposeUiTest.startCreating(live: LiveLibrary) {
    openLorebooks(live)
    tap(Res.string.create)
    waitFor(hasText(text(Res.string.not_saved_yet)))
  }

  private fun ComposeUiTest.back() = runOnIdle { backInput.back() }

  @Test
  fun `Create pushes a new Lorebook's page`() = runComposeUiTest {
    LiveLibrary.use { live ->
      openLorebooks(live)
      waitFor(hasText(text(Res.string.lorebooks_empty)))
      tap(Res.string.create)

      waitFor(hasText(text(Res.string.not_saved_yet)))
      waitFor(hasText(text(Res.string.new_lorebook)))
      none(hasText(text(Res.string.lorebooks_empty)))
    }
  }

  @Test
  fun `the header name follows the Name field`() = runComposeUiTest {
    LiveLibrary.use { live ->
      startCreating(live)
      typeName("Sea Roads")

      waitFor(hasText("Sea Roads") and !hasSetTextAction())
      none(hasText(text(Res.string.new_lorebook)))
    }
  }

  @Test
  fun `on expanded width a new Lorebook's row appears at the top, selected, after its first Save`() =
    runComposeUiTest {
      LiveLibrary.use { live ->
        live.stored(harbor)
        openLorebooks(live, EXPANDED)
        tap(Res.string.create_lorebook)
        waitFor(hasText(text(Res.string.not_saved_yet)))
        none(hasText("Sea Roads") and hasClickAction())
        typeName("Sea Roads")
        tap(Res.string.save)

        val row = hasText("Sea Roads") and hasClickAction() and isSelected()
        waitFor(row)
        val newTop = onAllNodes(row).onFirst().fetchSemanticsNode().boundsInRoot.top
        val oldTop = onAllNodes(hasText("Old Harbor") and hasClickAction()).onFirst().fetchSemanticsNode()
          .boundsInRoot.top
        assertTrue(newTop < oldTop)
      }
    }

  @Test
  fun `a save says Saving with Save disabled, then shows the Saved Snackbar`() = runComposeUiTest {
    LiveLibrary.use { live ->
      openHarbor(live)
      typeName("Old Harbour")
      live.writes.hold()
      tap(Res.string.save)

      waitFor(hasText(text(Res.string.saving)))
      onAllNodes(hasText(text(Res.string.saving)) and hasClickAction()).onFirst().assertIsNotEnabled()
      live.writes.release()

      waitFor(hasText(text(Res.string.snack_saved, "Old Harbour")))
    }
  }

  @Test
  fun `a save that fails says it wasn't saved and keeps what was typed`() = runComposeUiTest {
    LiveLibrary.use { live ->
      openHarbor(live)
      typeName("Old Harbour")
      live.failingWrite = LorebookWritePoint.RowWritten
      tap(Res.string.save)

      waitFor(hasText(text(Res.string.not_saved, "Old Harbour"), substring = true))
      waitFor(hasText(text(Res.string.not_saved_detail), substring = true))
      waitFor(hasSetTextAction() and hasText("Old Harbour"))
    }
  }

  @Test
  fun `Export is disabled with unsaved changes and says to save them first`() = runComposeUiTest {
    LiveLibrary.use { live ->
      openHarbor(live)
      typeName("Old Harbour")
      openPageMenu()

      waitFor(hasText(text(Res.string.save_changes_first)))
      onAllNodes(hasText(text(Res.string.export), substring = true) and hasClickAction()).onFirst()
        .assertIsNotEnabled()
    }
  }

  @Test
  fun `leaving a changed Lorebook asks to discard the changes`() = runComposeUiTest {
    LiveLibrary.use { live ->
      openHarbor(live)
      typeName("Old Harbour")
      back()

      waitFor(hasText(text(Res.string.discard_title)))
      waitFor(hasText(text(Res.string.changes_not_saved, "Old Harbor")))
      tap(Res.string.discard)
      waitForNone(hasSetTextAction())
      waitFor(hasText("Old Harbor") and hasClickAction())
    }
  }

  @Test
  fun `leaving a named new Lorebook asks to discard it`() = runComposeUiTest {
    LiveLibrary.use { live ->
      startCreating(live)
      typeName("Draft")
      back()

      waitFor(hasText(text(Res.string.discard_lorebook_title)))
      waitFor(hasText(text(Res.string.discard_new_lorebook, "Draft")))
    }
  }

  @Test
  fun `leaving a changed unnamed new Lorebook asks without a name`() = runComposeUiTest {
    LiveLibrary.use { live ->
      startCreating(live)
      tap(isToggleable())
      back()

      waitFor(hasText(text(Res.string.discard_lorebook_title)))
      waitFor(hasText(text(Res.string.discard_new_lorebook_unnamed)))
    }
  }

  @Test
  fun `leaving an unchanged new Lorebook asks nothing`() = runComposeUiTest {
    LiveLibrary.use { live ->
      startCreating(live)
      back()

      waitForNone(hasText(text(Res.string.not_saved_yet)))
      none(hasText(text(Res.string.discard_lorebook_title)))
      waitFor(hasText(text(Res.string.lorebooks_empty)))
    }
  }

  @Test
  fun `Delete says Deleting with both buttons disabled, then closes the page with a Snackbar`() = runComposeUiTest {
    LiveLibrary.use { live ->
      openHarbor(live)
      openPageMenu()
      tap(Res.string.delete)
      live.writes.hold()
      tap(Res.string.delete)

      waitFor(hasText(text(Res.string.deleting)))
      onAllNodes(hasText(text(Res.string.deleting)) and hasClickAction()).onFirst().assertIsNotEnabled()
      onAllNodes(hasText(text(Res.string.cancel)) and hasClickAction()).onFirst().assertIsNotEnabled()
      live.writes.release()

      waitFor(hasText(text(Res.string.snack_deleted, "Old Harbor")))
      waitForNone(pageMenu())
      waitFor(hasText(text(Res.string.lorebooks_empty)))
    }
  }

  @Test
  fun `after a Delete on expanded width focus moves to the row that took its place`() = runComposeUiTest {
    LiveLibrary.use { live ->
      live.stored(harbor)
      live.stored(Lorebook(Uuid.random(), "Sky Isles", global = false, entries = emptyList()))
      openLorebooks(live, EXPANDED)
      tap(hasText("Sky Isles") and hasClickAction())
      waitFor(pageMenu("Sky Isles").inDetailHeader())
      onNode(pageMenu("Sky Isles").inDetailHeader()).performClick()
      tap(Res.string.delete)
      tap(Res.string.delete)

      waitFor(hasText(text(Res.string.snack_deleted, "Sky Isles")))
      waitFor(hasText("Old Harbor") and hasClickAction() and isFocused())
    }
  }

  @Test
  fun `a failed Delete says so and is retried`() = runComposeUiTest {
    LiveLibrary.use { live ->
      openHarbor(live)
      live.failingWrite = LorebookWritePoint.DeleteChildrenRemoved
      openPageMenu()
      tap(Res.string.delete)
      tap(Res.string.delete)

      waitFor(hasText(text(Res.string.delete_failed, "Old Harbor"), substring = true))
      live.failingWrite = null
      tap(Res.string.retry)
      tap(Res.string.delete)

      waitFor(hasText(text(Res.string.snack_deleted, "Old Harbor")))
    }
  }

  @Test
  fun `Add an entry pushes the entry's page, and going back keeps the entry without asking`() = runComposeUiTest {
    LiveLibrary.use { live ->
      openHarbor(live)
      tapOnPage(Res.string.lorebook_add_entry)

      waitFor(hasText(text(Res.string.lorebook_entry_new)))
      none(hasText(text(Res.string.lorebook_add_entry)))
      back()

      waitFor(hasText(text(Res.string.lorebook_add_entry)))
      none(hasText(text(Res.string.discard_title)))
      waitFor(hasText(text(Res.string.lorebook_entry_unnamed)))
    }
  }
}
