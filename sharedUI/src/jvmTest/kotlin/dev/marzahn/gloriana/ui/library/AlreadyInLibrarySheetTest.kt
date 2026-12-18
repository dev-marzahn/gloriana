package dev.marzahn.gloriana.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.AlreadyInLibrary
import dev.marzahn.gloriana.logic.characters.CharacterSummary
import dev.marzahn.gloriana.logic.characters.LorebooksOnUpdate
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.uuid.Uuid

private const val FILE = "Mira.png"

private const val UPDATING =
  "Import Mira.png as a second Character, or update the one you have. " +
    "Updating replaces its fields, pictures and assets with the file's, and keeps its place and its pronouns."

private const val UPDATING_JSON =
  "Import Mira.png as a second Character, or update the one you have. " +
    "Updating replaces its fields and every picture or file it links to with the file's, " +
    "and keeps its place, its pronouns and the pictures and files stored in Gloriana."

private const val CANT_UNDO = "This can't be undone."

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class AlreadyInLibrarySheetTest {
  private fun question(lorebooks: LorebooksOnUpdate, fileHoldsNoFiles: Boolean = false): AlreadyInLibrary {
    val existing = CharacterSummary(Uuid.random(), "Mira", null, creator = "", characterVersion = "")
    return AlreadyInLibrary(FILE, existing, 0, lorebooks, fileHoldsNoFiles)
  }

  private fun saysExactly(question: AlreadyInLibrary, paragraph: String) = runComposeUiTest {
    setContent {
      Box(Modifier.size(400.dp, 900.dp)) {
        GlorianaTheme(WidthClass.of(400.dp)) { AlreadyInLibrarySheet(question, {}) }
      }
    }
    onNodeWithText(paragraph).assertExists()
  }

  @Test
  fun `with no Lorebook involved it says nothing about Lorebooks`() =
    saysExactly(question(LorebooksOnUpdate.NoneInvolved), "$UPDATING $CANT_UNDO")

  @Test
  fun `a file without files says so before the Lorebook sentence`() = saysExactly(
    question(LorebooksOnUpdate.StayAttached, fileHoldsNoFiles = true),
    "$UPDATING_JSON Its Lorebooks stay attached. $CANT_UNDO",
  )

  @Test
  fun `Lorebooks that stay attached say so`() =
    saysExactly(question(LorebooksOnUpdate.StayAttached), "$UPDATING Its Lorebooks stay attached. $CANT_UNDO")

  @Test
  fun `a file's Lorebook attached beside the others says so`() = saysExactly(
    question(LorebooksOnUpdate.FileAttachedBeside),
    "$UPDATING Its Lorebooks stay attached, and the file's is attached beside them. $CANT_UNDO",
  )

  @Test
  fun `a Lorebook the file refreshes is named`() = saysExactly(
    question(LorebooksOnUpdate.FileRefreshes("Old Harbor")),
    "$UPDATING Its Lorebooks stay attached, and Old Harbor gets the file's entries in place of its own, " +
      "wherever it's attached. $CANT_UNDO",
  )

  @Test
  fun `a file's Lorebook attached to a Character without one says so`() = saysExactly(
    question(LorebooksOnUpdate.FileAttached),
    "$UPDATING The file's Lorebook is attached. $CANT_UNDO",
  )

  @Test
  fun `a file without files names each Lorebook case in its own paragraph`() {
    saysExactly(question(LorebooksOnUpdate.NoneInvolved, true), "$UPDATING_JSON $CANT_UNDO")
    saysExactly(
      question(LorebooksOnUpdate.FileAttachedBeside, true),
      "$UPDATING_JSON Its Lorebooks stay attached, and the file's is attached beside them. $CANT_UNDO",
    )
    saysExactly(
      question(LorebooksOnUpdate.FileRefreshes("Old Harbor"), true),
      "$UPDATING_JSON Its Lorebooks stay attached, and Old Harbor gets the file's entries in place of its own, " +
        "wherever it's attached. $CANT_UNDO",
    )
    saysExactly(
      question(LorebooksOnUpdate.FileAttached, true),
      "$UPDATING_JSON The file's Lorebook is attached. $CANT_UNDO",
    )
  }
}
