package dev.marzahn.gloriana.ui.itempages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EditedItem
import dev.marzahn.gloriana.ui.navigation.ItemPageRoute
import dev.marzahn.gloriana.ui.navigation.LibraryKind
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.changes_not_saved
import dev.marzahn.gloriana.ui.resources.discard_new_persona
import dev.marzahn.gloriana.ui.resources.discard_new_persona_unnamed
import dev.marzahn.gloriana.ui.resources.discard_new_shortcut
import dev.marzahn.gloriana.ui.resources.discard_persona_title
import dev.marzahn.gloriana.ui.resources.discard_shortcut_title
import dev.marzahn.gloriana.ui.resources.discard_title
import dev.marzahn.gloriana.ui.resources.quit_name_new_persona
import dev.marzahn.gloriana.ui.resources.quit_name_new_shortcut_button
import dev.marzahn.gloriana.ui.testing.text
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ItemPageEffectsTest {
  private data class Page(val name: String) : NavKey

  private val newByName = NewItemLeaveCopy(
    Res.string.discard_persona_title,
    NewItemMessage.ByName(Res.string.discard_new_persona_unnamed, Res.string.discard_new_persona),
    Res.string.quit_name_new_persona,
  )

  private val newFixed = NewItemLeaveCopy(
    Res.string.discard_shortcut_title,
    NewItemMessage.Fixed(Res.string.discard_new_shortcut),
    Res.string.quit_name_new_shortcut_button,
  )

  private fun navigator(vararg pushed: NavKey) = ShellNavigator(
    Destination.entries.associateWith { mutableListOf(it.root) },
    mutableStateOf(Destination.Library),
    mutableStateOf(LibraryKind.Characters),
  ).apply { pushed.forEach { push(it, Destination.Library) } }

  private data class Item(val name: String) : EditedItem

  private data class ItemPage(override val edited: Item, val from: Destination) : ItemPageRoute

  private class TestPage(val route: NavKey) {
    var gone by mutableStateOf(false)
    var shownRoute: NavKey? by mutableStateOf(route)
    var shown by mutableStateOf(true)
    var losesEdits = false
    var closed = 0
    var discarded = 0
  }

  private fun ComposeUiTest.show(
    navigator: ShellNavigator,
    page: TestPage,
    copy: @Composable () -> LeaveCopy? = { null },
  ) {
    setContent {
      CompositionLocalProvider(LocalShellNavigator provides navigator) {
        if (page.shown) {
          ItemPageEffects(
            destination = Destination.Library,
            route = page.route,
            shownRoute = page.shownRoute,
            leaving = PageLeaving(copy(), losesEdits = { page.losesEdits }, discard = { page.discarded++ }),
            onClose = { page.closed++ },
            gone = page.gone,
          )
        }
      }
    }
    waitForIdle()
  }

  @Test
  fun aGonePageClosesItselfAndEverythingAboveIt() = runComposeUiTest {
    val page = TestPage(Page("a"))
    val navigator = navigator(page.route, Page("above"))
    show(navigator, page)
    assertEquals(3, navigator.stack(Destination.Library).size)

    page.gone = true
    waitForIdle()

    assertEquals(listOf(Destination.Library.root), navigator.stack(Destination.Library))
  }

  @Test
  fun aNewPageOnceSavedIsReplacedByTheSavedRouteInPlace() = runComposeUiTest {
    val page = TestPage(Page("new"))
    val navigator = navigator(page.route, Page("above"))
    show(navigator, page)

    assertEquals(listOf(Destination.Library.root, page.route, Page("above")), navigator.stack(Destination.Library))

    page.shownRoute = Page("saved")
    waitForIdle()

    assertEquals(
      listOf(Destination.Library.root, Page("saved"), Page("above")),
      navigator.stack(Destination.Library),
    )
  }

  @Test
  fun aPageStillOnAStackKeepsItsSessionWhenItLeavesTheScreen() = runComposeUiTest {
    val page = TestPage(Page("a"))
    show(navigator(page.route), page)

    page.shown = false
    waitForIdle()

    assertEquals(0, page.closed)
  }

  @Test
  fun aPageKeepsItsSessionWhileAnotherPageOfTheSameItemIsOnAnyStack() = runComposeUiTest {
    val page = TestPage(ItemPage(Item("ada"), Destination.Library))
    val navigator = navigator().apply { push(ItemPage(Item("ada"), Destination.Chats), Destination.Chats) }
    show(navigator, page)

    page.shown = false
    waitForIdle()

    assertEquals(0, page.closed)
  }

  @Test
  fun aPageOffEveryStackClosesItsSessionOnce() = runComposeUiTest {
    val page = TestPage(Page("a"))
    show(navigator(), page)

    page.shown = false
    waitForIdle()

    assertEquals(1, page.closed)
  }

  @Test
  fun theGuardAsksOnlyWhileThePageLosesEditsAndDiscardsThroughThePage() = runComposeUiTest {
    val page = TestPage(Page("a"))
    val navigator = navigator(page.route)
    show(navigator, page) { leaveCopy("Ada", "", newByName) }
    assertTrue(navigator.unsavedPages.isEmpty())

    page.losesEdits = true
    val asked = navigator.unsavedPages.single()
    asked.discard()

    assertEquals(text(Res.string.discard_title), asked.leavingTitle)
    assertEquals(text(Res.string.changes_not_saved, "Ada"), asked.leavingMessage)
    assertEquals("Ada", asked.quittingName)
    assertEquals(1, page.discarded)
  }

  @Test
  fun aNewItemsCopyNamesWhatWasTypedOrFallsBackWhenNothingWas() = runComposeUiTest {
    var named: LeaveCopy? = null
    var unnamed: LeaveCopy? = null
    var fixed: LeaveCopy? = null
    setContent {
      named = leaveCopy(null, "  Mira ", newByName)
      unnamed = leaveCopy(null, "   ", newByName)
      fixed = leaveCopy(null, "Wave", newFixed)
    }
    waitForIdle()

    assertEquals(text(Res.string.discard_persona_title), named?.title)
    assertEquals(text(Res.string.discard_new_persona, "Mira"), named?.message)
    assertEquals("Mira", named?.quittingName)
    assertEquals(text(Res.string.discard_new_persona_unnamed), unnamed?.message)
    assertEquals(text(Res.string.quit_name_new_persona), unnamed?.quittingName)
    assertEquals(text(Res.string.discard_shortcut_title), fixed?.title)
    assertEquals(text(Res.string.discard_new_shortcut), fixed?.message)
    assertEquals("Wave", fixed?.quittingName)
  }
}
