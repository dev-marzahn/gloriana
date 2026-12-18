package dev.marzahn.gloriana.ui.lists

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.logic.personas.Persona
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.LocalWorkbenchPanes
import dev.marzahn.gloriana.ui.navigation.WorkbenchPanes
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.personas.PersonaItem
import dev.marzahn.gloriana.ui.personas.PersonaRoute
import dev.marzahn.gloriana.ui.personas.PersonasActions
import dev.marzahn.gloriana.logic.search.PersonaSort
import dev.marzahn.gloriana.ui.folders.LibraryBrowseState
import dev.marzahn.gloriana.ui.folders.LibraryFilterState
import dev.marzahn.gloriana.ui.personas.PersonasContent
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.done
import dev.marzahn.gloriana.ui.resources.library_kind_personas
import dev.marzahn.gloriana.ui.resources.list_keys_esc_back
import dev.marzahn.gloriana.ui.resources.list_keys_esc_done
import dev.marzahn.gloriana.ui.resources.list_keys_esc_put_back
import dev.marzahn.gloriana.ui.resources.list_keys_move
import dev.marzahn.gloriana.ui.resources.list_keys_space_drop
import dev.marzahn.gloriana.ui.resources.list_keys_space_lift
import dev.marzahn.gloriana.ui.resources.model_settings
import dev.marzahn.gloriana.ui.resources.reorder_kind
import dev.marzahn.gloriana.ui.resources.reorder_move_row
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.testing.rememberUnstoredMoves
import dev.marzahn.gloriana.ui.testing.tap
import dev.marzahn.gloriana.ui.testing.tapDestination
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L
private const val DRAG_STEPS = 6
private const val FRAMES_WHILE_DRAGGED_MILLIS = 200L

private val EXPANDED_WIDTH = 1200.dp
private val COMPACT_WIDTH = 400.dp
private val WINDOW_HEIGHT = 900.dp

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class KeyHintFooterTest {
  private fun ComposeUiTest.show(library: LiveLibrary, width: Dp = EXPANDED_WIDTH) {
    setContent { library.Show { Box(Modifier.size(width, WINDOW_HEIGHT)) { App() } } }
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.footer(): List<String> =
    onAllNodes(hasAnyAncestor(hasTestTag(KEY_HINT_FOOTER_TAG)), useUnmergedTree = true)
      .fetchSemanticsNodes()
      .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }
      .map { it.text }

  private suspend fun ComposeUiTest.waitForFooter(vararg hints: StringResource) {
    val expected = hints.map { getString(it) }
    waitUntil(timeoutMillis = WAIT_MILLIS) { footer() == expected }
  }

  private fun ComposeUiTest.assertNoFooter() {
    waitForIdle()
    assertTrue(footer().isEmpty(), "footer shows ${footer()}")
  }

  private suspend fun ComposeUiTest.openPersonas(library: LiveLibrary, width: Dp = EXPANDED_WIDTH) {
    show(library, width)
    tapDestination(Res.string.destination_library)
    tap(hasText(getString(Res.string.library_kind_personas)) and hasClickAction())
    waitFor(hasText(library.defaultPersona().fields.name))
  }

  private suspend fun ComposeUiTest.startReordering() {
    tap(hasContentDescription(getString(Res.string.reorder_kind, getString(Res.string.library_kind_personas))))
    waitFor(hasText(getString(Res.string.done)) and hasClickAction())
  }

  private suspend fun ComposeUiTest.handle(name: String): SemanticsNodeInteraction {
    val handle = hasContentDescription(getString(Res.string.reorder_move_row, name))
    waitFor(handle)
    return onAllNodes(handle).onFirst()
  }

  private fun ComposeUiTest.showPersonasPaneWithAPageOpen(library: LiveLibrary, personas: List<Persona>) {
    val freshPageStore = object : ViewModelStoreOwner {
      override val viewModelStore = ViewModelStore()
    }
    val open = WorkbenchPanes(listOf(NavEntry<NavKey>(PersonaRoute.Saved(Uuid.random())) { Text("open") }))
    setContent {
      library.Show {
        CompositionLocalProvider(
          LocalShellNavigator provides rememberShellNavigator(Destination.Library),
          LocalViewModelStoreOwner provides freshPageStore,
          LocalWorkbenchPanes provides open,
        ) {
          Box(Modifier.size(EXPANDED_WIDTH, WINDOW_HEIGHT)) {
            GlorianaTheme(WidthClass.of(EXPANDED_WIDTH)) {
              WithoutSystemBars {
                val listing = Listing.Loaded(personas.map { PersonaItem(it, avatarPath = null) }, null)
                val browse = LibraryBrowseState(LibraryFilterState(PersonaSort.YourOrder), totalItems = personas.size)
                PersonasContent(listing, browse, null, PersonasActions(), RowsShown.None, {}, rememberUnstoredMoves())
              }
            }
          }
        }
      }
    }
  }

  @Test
  fun aListPaneShowsEscBackOnlyWhileSomethingIsOpen() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPersonas(library)
      assertNoFooter()

      tap(hasText(library.defaultPersona().fields.name) and hasClickAction())

      waitForFooter(Res.string.list_keys_esc_back)
    }
  }

  @Test
  fun settingsShowsTheFooterOnItsListPane() = runComposeUiTest {
    LiveLibrary.use { library ->
      show(library)
      tapDestination(Res.string.destination_settings)

      tap(hasText(getString(Res.string.model_settings)) and hasClickAction())

      waitForFooter(Res.string.list_keys_esc_back)
    }
  }

  @Test
  fun anEmptyPersonasPaneHasNoFooter() = runComposeUiTest {
    LiveLibrary.use { library ->
      showPersonasPaneWithAPageOpen(library, emptyList())

      assertNoFooter()
    }
  }

  @Test
  fun aPersonasPaneWithAPersonaShowsTheFooter() = runComposeUiTest {
    LiveLibrary.use { library ->
      showPersonasPaneWithAPageOpen(library, listOf(library.defaultPersona()))

      waitForFooter(Res.string.list_keys_esc_back)
    }
  }

  @Test
  fun reorderModeSwapsInLiftAndDone() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.createdPersona("Wren")
      openPersonas(library)

      startReordering()

      waitForFooter(Res.string.list_keys_space_lift, Res.string.list_keys_esc_done)
    }
  }

  @Test
  fun aRowLiftedByKeysShowsMoveDropAndPutBackUntilItDrops() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.createdPersona("Wren")
      openPersonas(library)
      startReordering()
      val handle = handle("Wren").also { it.performSemanticsAction(SemanticsActions.RequestFocus) }

      handle.performKeyInput { pressKey(Key.Spacebar) }
      waitForFooter(Res.string.list_keys_move, Res.string.list_keys_space_drop, Res.string.list_keys_esc_put_back)

      handle.performKeyInput { pressKey(Key.Spacebar) }
      waitForFooter(Res.string.list_keys_space_lift, Res.string.list_keys_esc_done)
    }
  }

  @Test
  fun aRowDraggedByPointerKeepsTheReorderHints() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.createdPersona("Wren")
      openPersonas(library)
      startReordering()
      val handle = handle("Wren")
      val reorderHints = listOf(getString(Res.string.list_keys_space_lift), getString(Res.string.list_keys_esc_done))
      mainClock.autoAdvance = false

      handle.performTouchInput {
        down(center)
        repeat(DRAG_STEPS) { moveBy(Offset(0f, -height / 2f)) }
      }
      mainClock.advanceTimeBy(FRAMES_WHILE_DRAGGED_MILLIS)

      assertEquals(reorderHints, footer())
      handle.performTouchInput { up() }
      mainClock.autoAdvance = true
    }
  }

  @Test
  fun compactHasNoFooter() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPersonas(library, COMPACT_WIDTH)
      tap(hasText(library.defaultPersona().fields.name) and hasClickAction())

      assertNoFooter()
    }
  }
}
