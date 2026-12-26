package dev.marzahn.gloriana.ui.personas

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.personas.Persona
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.search.PersonaSort
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.folders.LibraryBrowseState
import dev.marzahn.gloriana.ui.folders.LibraryFilterState
import dev.marzahn.gloriana.ui.folders.testLibraryBrowseActions
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowsShown
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.default_mark
import dev.marzahn.gloriana.ui.testing.rememberUnstoredMoves
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class PersonaDefaultMarkTest {
  private fun personaItem(name: String) = PersonaItem(
    persona = Persona(Uuid.random(), PersonaFields(name = name)),
    avatarPath = null,
  )

  @Test
  fun aSoleDefaultPersonaNamedDefaultHidesTheMarkInTheList() = runComposeUiTest {
    val sole = personaItem("Default")
    setContent {
      GlorianaTheme(widthClass = WidthClass.Compact) {
        CompositionLocalProvider(LocalShellNavigator provides rememberShellNavigator(Destination.Library)) {
          Box(Modifier.size(400.dp, 600.dp)) {
            PersonasContent(
              listing = Listing.Loaded(listOf(sole), sole.id),
              browse = LibraryBrowseState(LibraryFilterState(PersonaSort.YourOrder), totalItems = 1),
              searchResults = null,
              actions = PersonasActions(testLibraryBrowseActions()),
              shown = RowsShown.None,
              kindPicker = {},
              moves = rememberUnstoredMoves(),
            )
          }
        }
      }
    }
    waitForIdle()
    val markLabel = getString(Res.string.default_mark)
    val rowTexts = onNode(hasClickAction() and hasText("Default")).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    assertEquals(1, rowTexts.count { it == markLabel }, "sole row texts=$rowTexts")
  }

  @Test
  fun aDuplicateDefaultPersonaNameRestoresTheMarkOnlyOnTheDefaultInTheList() = runComposeUiTest {
    val defaultItem = personaItem("Default")
    val duplicate = personaItem("default")
    setContent {
      GlorianaTheme(widthClass = WidthClass.Compact) {
        CompositionLocalProvider(LocalShellNavigator provides rememberShellNavigator(Destination.Library)) {
          Box(Modifier.size(400.dp, 600.dp)) {
            PersonasContent(
              listing = Listing.Loaded(listOf(defaultItem, duplicate), defaultItem.id),
              browse = LibraryBrowseState(LibraryFilterState(PersonaSort.YourOrder), totalItems = 2),
              searchResults = null,
              actions = PersonasActions(testLibraryBrowseActions()),
              shown = RowsShown.None,
              kindPicker = {},
              moves = rememberUnstoredMoves(),
            )
          }
        }
      }
    }
    waitForIdle()
    val markLabel = getString(Res.string.default_mark)
    val defaultRowTexts = onNode(hasClickAction() and hasText("Default")).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    val duplicateRowTexts = onNode(hasClickAction() and hasText("default")).fetchSemanticsNode()
      .config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    assertEquals(2, defaultRowTexts.count { it == markLabel }, "default row texts=$defaultRowTexts")
    assertEquals(0, duplicateRowTexts.count { it == markLabel }, "duplicate row texts=$duplicateRowTexts")
  }
}
