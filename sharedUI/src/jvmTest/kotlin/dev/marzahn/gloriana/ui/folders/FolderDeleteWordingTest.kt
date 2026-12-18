package dev.marzahn.gloriana.ui.folders

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.folders.Folder
import dev.marzahn.gloriana.logic.folders.FolderDeletePreview
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.folder_delete_personas_part
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class FolderDeleteWordingTest {
  private val folder = Folder(
    id = Uuid.parse("00000000-0000-0000-0000-000000000001"),
    kind = LibraryItemKind.Persona,
    name = "Travelers",
    parentId = null,
  )

  private fun linesFor(items: Int, folders: Int, parentName: String? = null): List<String> {
    var result: List<String> = emptyList()
    runComposeUiTest {
      setContent {
        GlorianaTheme(WidthClass.Compact) {
          result = buildDeleteFolderLines(
            preview = FolderDeletePreview(
              folder = folder,
              parentName = parentName,
              directItemCount = items,
              directFolderCount = folders,
              renames = emptyList(),
            ),
            itemPlural = Res.plurals.folder_delete_personas_part,
          )
        }
      }
    }
    return result
  }

  @Test
  fun singularItemAndSubFolderUseSingularVerb() {
    assertEquals(
      listOf("Its 1 Persona moves up to the top level. Nothing in it is deleted."),
      linesFor(items = 1, folders = 0),
    )
    assertEquals(
      listOf("Its 1 Folder moves up to the top level. Nothing in it is deleted."),
      linesFor(items = 0, folders = 1),
    )
    assertEquals(
      listOf("Its 1 Persona moves up to Stories. Nothing in it is deleted."),
      linesFor(items = 1, folders = 0, parentName = "Stories"),
    )
    assertEquals(
      listOf("Its 1 Folder moves up to Stories. Nothing in it is deleted."),
      linesFor(items = 0, folders = 1, parentName = "Stories"),
    )
  }

  @Test
  fun pluralOrCompoundContentsUsePluralVerb() {
    assertEquals(
      listOf("Its 2 Personas move up to the top level. Nothing in it is deleted."),
      linesFor(items = 2, folders = 0),
    )
    assertEquals(
      listOf("Its 2 Folders move up to the top level. Nothing in it is deleted."),
      linesFor(items = 0, folders = 2),
    )
    assertEquals(
      listOf("Its 1 Persona and 1 Folder move up to the top level. Nothing in it is deleted."),
      linesFor(items = 1, folders = 1),
    )
    assertEquals(
      listOf("Its 1 Persona and 1 Folder move up to Stories. Nothing in it is deleted."),
      linesFor(items = 1, folders = 1, parentName = "Stories"),
    )
  }
}
