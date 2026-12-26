package dev.marzahn.gloriana.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.chats.ChatsContent
import dev.marzahn.gloriana.ui.chats.ChatsRoute
import dev.marzahn.gloriana.ui.chats.ChatsState
import dev.marzahn.gloriana.ui.chats.rememberChatTimes
import dev.marzahn.gloriana.ui.chats.testChatsActions
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.folders.testLibraryBrowseActions
import dev.marzahn.gloriana.ui.library.LibraryActions
import dev.marzahn.gloriana.ui.library.LibraryContent
import dev.marzahn.gloriana.ui.library.LibraryRoute
import dev.marzahn.gloriana.ui.library.LibraryState
import dev.marzahn.gloriana.ui.lists.ReorderableList
import dev.marzahn.gloriana.ui.lists.RowsShown
import dev.marzahn.gloriana.ui.lists.rememberReorderableList
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.ShellNavigator
import dev.marzahn.gloriana.ui.navigation.TitleControls
import dev.marzahn.gloriana.ui.navigation.TitleCreate
import dev.marzahn.gloriana.ui.navigation.TopLevelContent
import dev.marzahn.gloriana.ui.navigation.TopLevelScreen
import dev.marzahn.gloriana.ui.navigation.WORKBENCH_DETAIL_PANE_TAG
import dev.marzahn.gloriana.ui.navigation.WhileRootShown
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.app_name
import dev.marzahn.gloriana.ui.resources.chats_empty_heading
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.create_title
import dev.marzahn.gloriana.ui.resources.destination_chats
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.ic_person_add
import dev.marzahn.gloriana.ui.resources.library_empty
import dev.marzahn.gloriana.ui.resources.settings_group_every_connection
import dev.marzahn.gloriana.ui.settings.ConnectionsList
import dev.marzahn.gloriana.ui.settings.SettingsActions
import dev.marzahn.gloriana.ui.settings.SettingsContent
import dev.marzahn.gloriana.ui.settings.SettingsRoute
import dev.marzahn.gloriana.ui.settings.SettingsState
import dev.marzahn.gloriana.ui.testing.BackInput
import dev.marzahn.gloriana.ui.testing.InstallBackInput
import dev.marzahn.gloriana.ui.testing.rememberUnstoredMoves
import kotlinx.coroutines.flow.MutableSharedFlow
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private val WindowHeight = 700.dp

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class ShellTest {
  private data object Pushed : NavKey

  private class ReorderingSettings {
    lateinit var list: ReorderableList

    val screen: @Composable () -> Unit = {
      list = rememberReorderableList(rememberUnstoredMoves()) { it }
    }

    fun startReordering() = checkNotNull(list.control(REORDER_KIND, rowCount = 2)).onStart()
  }

  private class Harness(val back: BackInput) {
    val escapeKey = EscapeKey()
    lateinit var navigator: ShellNavigator

    fun pressEscape() = escapeKey.goBack(back::back)
  }

  private fun inDetailPane(text: String) = hasText(text) and hasAnyAncestor(hasTestTag(WORKBENCH_DETAIL_PANE_TAG))

  private fun ComposeUiTest.showApp(
    width: Dp,
    hasSystemBack: Boolean = false,
    library: @Composable () -> Unit = {
      LibraryContent(LibraryState.Empty, LibraryActions(testLibraryBrowseActions()))
    },
    settings: @Composable () -> Unit = {
      SettingsContent(
        SettingsState(ConnectionsList.Loaded(emptyList())),
        SettingsActions(onOpen = {}, onCreate = {}, onIntent = {}, onPickTavoBackup = {}, onPickSillyTavern = {}),
        selected = null,
        rows = RowsShown.None,
        moves = rememberUnstoredMoves(),
      )
    },
  ): Harness {
    val harness = Harness(BackInput())
    setContent {
      InstallBackInput(harness.back)
      harness.navigator = rememberShellNavigator(Destination.Library)
      Box(Modifier.size(width, WindowHeight)) {
        GlorianaApp(
          entryProvider<NavKey> {
            entry<ChatsRoute> {
              ChatsContent(
                ChatsState.Loaded(emptyList()),
                testChatsActions(),
                null,
                rememberChatTimes(),
              )
            }
            entry<LibraryRoute> { library() }
            entry<SettingsRoute> { settings() }
            entry<Pushed> { Text(PUSHED) }
          },
          navigator = harness.navigator,
          hasSystemBack = hasSystemBack,
          escapeKey = harness.escapeKey,
        )
      }
    }
    return harness
  }

  @Test
  fun compactOpensToTheEmptyLibraryWithTheBottomBar() = runComposeUiTest {
    showApp(400.dp)
    val empty = onNodeWithText(getString(Res.string.library_empty)).assertIsDisplayed().getBoundsInRoot()
    assertEquals(2, onAllNodesWithText(getString(Res.string.destination_library)).fetchSemanticsNodes().size)
    val settings = onNodeWithText(getString(Res.string.destination_settings)).getBoundsInRoot()
    assertTrue(settings.top >= empty.bottom, "the bar's $settings sits under the page's $empty")
    assertTrue(settings.bottom <= WindowHeight, "the bar's $settings is cut off at the window's bottom")
  }

  @Test
  fun pickingADestinationShowsIt() = runComposeUiTest {
    showApp(400.dp)
    onNodeWithText(getString(Res.string.destination_chats)).performClick()
    waitForIdle()
    onNodeWithText(getString(Res.string.chats_empty_heading)).assertIsDisplayed()
  }

  @Test
  fun mediumShowsTheLabelledRailInsteadOfTheBar() = runComposeUiTest {
    showApp(700.dp)
    val settings = onNodeWithText(getString(Res.string.destination_settings)).getBoundsInRoot()
    val empty = onNodeWithText(getString(Res.string.library_empty)).getBoundsInRoot()
    assertTrue(settings.right <= empty.left, "the rail's $settings sits before the page's $empty")
  }

  @Test
  fun expandedShowsTheWorkbenchWithAnIconOnlyRail() = runComposeUiTest {
    showApp(1000.dp)
    onNodeWithText(getString(Res.string.library_empty)).assertIsDisplayed()
    onNodeWithContentDescription(getString(Res.string.destination_settings)).assertExists()
    onNodeWithText(getString(Res.string.destination_settings)).assertDoesNotExist()
    assertEquals(1, onAllNodesWithText(getString(Res.string.destination_library)).fetchSemanticsNodes().size)
  }

  @Test
  fun expandedOpensAPushedScreenInTheDetailPaneBesideTheList() = runComposeUiTest {
    val harness = showApp(1000.dp)
    runOnIdle { harness.navigator.push(Pushed) }
    onNode(inDetailPane(PUSHED)).assertIsDisplayed()
    onNodeWithText(getString(Res.string.destination_library)).assertIsDisplayed()
  }

  private fun ComposeUiTest.backPopsAPushedScreen(hasSystemBack: Boolean) {
    val harness = showApp(400.dp, hasSystemBack = hasSystemBack)
    runOnIdle { harness.navigator.push(Pushed) }
    onNodeWithText(PUSHED).assertIsDisplayed()
    runOnIdle { harness.back.back() }
    waitForIdle()
    onNodeWithText(PUSHED).assertDoesNotExist()
    assertEquals(Destination.Library, harness.navigator.current)
    assertEquals(listOf(Destination.Library.root), harness.navigator.stack(Destination.Library))
  }

  @Test
  fun backWithoutSystemBackPopsAPushedScreen() = runComposeUiTest { backPopsAPushedScreen(hasSystemBack = false) }

  @Test
  fun systemBackPopsAPushedScreenAndStaysInTheDestination() =
    runComposeUiTest { backPopsAPushedScreen(hasSystemBack = true) }

  @Test
  fun systemBackOnLibrarysRootGoesToChats() = runComposeUiTest {
    val harness = showApp(400.dp, hasSystemBack = true)
    runOnIdle { harness.back.back() }
    waitForIdle()
    assertEquals(Destination.Chats, harness.navigator.current)
  }

  @Test
  fun escapeWithSystemBackOnLibrarysRootDoesNothing() = runComposeUiTest {
    val harness = showApp(400.dp, hasSystemBack = true)
    runOnIdle { harness.pressEscape() }
    waitForIdle()
    assertEquals(Destination.Library, harness.navigator.current)
  }

  private fun ComposeUiTest.escapeOnSettingsRootStaysOnSettings(width: Dp) {
    val harness = showApp(width, hasSystemBack = true)
    runOnIdle { harness.navigator.select(Destination.Settings) }
    waitForIdle()
    runOnIdle { harness.pressEscape() }
    waitForIdle()
    assertEquals(Destination.Settings, harness.navigator.current)
  }

  @Test
  fun escapeWithSystemBackOnSettingsRootDoesNothingBesideTheBar() =
    runComposeUiTest { escapeOnSettingsRootStaysOnSettings(400.dp) }

  @Test
  fun escapeWithSystemBackOnSettingsRootDoesNothingBesideTheRail() =
    runComposeUiTest { escapeOnSettingsRootStaysOnSettings(700.dp) }

  private fun ComposeUiTest.escapeEndsReorderingOnSettingsRoot(width: Dp) {
    val reordering = ReorderingSettings()
    val harness = showApp(width, hasSystemBack = true, settings = reordering.screen)
    runOnIdle { harness.navigator.select(Destination.Settings) }
    waitForIdle()
    runOnIdle { reordering.startReordering() }
    waitForIdle()
    runOnIdle { harness.pressEscape() }
    waitForIdle()
    assertFalse(reordering.list.active, "Escape ends reorder mode")
    assertEquals(Destination.Settings, harness.navigator.current)
  }

  @Test
  fun escapeWithSystemBackEndsReorderingOnSettingsRootBesideTheBar() =
    runComposeUiTest { escapeEndsReorderingOnSettingsRoot(400.dp) }

  @Test
  fun escapeWithSystemBackEndsReorderingOnSettingsRootBesideTheRail() =
    runComposeUiTest { escapeEndsReorderingOnSettingsRoot(700.dp) }

  @Test
  fun escapeWithSystemBackPopsAPushedScreen() = runComposeUiTest {
    val harness = showApp(400.dp, hasSystemBack = true)
    runOnIdle { harness.navigator.push(Pushed) }
    onNodeWithText(PUSHED).assertIsDisplayed()
    runOnIdle { harness.pressEscape() }
    waitForIdle()
    onNodeWithText(PUSHED).assertDoesNotExist()
    assertEquals(listOf(Destination.Library.root), harness.navigator.stack(Destination.Library))
  }

  @Test
  fun backWithoutSystemBackOnATopLevelRootDoesNothing() = runComposeUiTest {
    val harness = showApp(1000.dp, hasSystemBack = false)
    runOnIdle { harness.back.back() }
    waitForIdle()
    assertEquals(Destination.Library, harness.navigator.current)
  }

  @Test
  fun aDoubleBackPopsOnceAndDoesNotCrash() = runComposeUiTest {
    val harness = showApp(400.dp, hasSystemBack = true)
    runOnIdle { harness.navigator.push(Pushed) }
    waitForIdle()
    runOnIdle {
      harness.back.back()
      harness.back.back()
    }
    waitForIdle()
    assertEquals(listOf(Destination.Library.root), harness.navigator.stack(Destination.Library))
  }

  @Test
  fun backDuringADestinationSwitchDoesNotCrash() = runComposeUiTest {
    val harness = showApp(400.dp)
    runOnIdle { harness.navigator.push(Pushed) }
    waitForIdle()
    mainClock.autoAdvance = false
    runOnIdle { harness.navigator.select(Destination.Chats) }
    mainClock.advanceTimeBy(SWITCH_MIDWAY_MILLIS)
    runOnIdle { harness.back.back() }
    mainClock.autoAdvance = true
    waitForIdle()
    assertEquals(Destination.Chats, harness.navigator.current)
    assertEquals(listOf(Destination.Chats.root), harness.navigator.stack(Destination.Chats))
  }

  @Test
  fun workbenchRailIsOneSelectableGroup() = runComposeUiTest {
    showApp(1000.dp)
    val chats = hasContentDescription(getString(Res.string.destination_chats))
    onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup) and hasAnyDescendant(chats))
      .assertExists()
  }

  @Test
  fun workbenchRailKeepsItsItemsApartAndSettingsAtTheFoot() = runComposeUiTest {
    showApp(1000.dp)
    val mark = onNodeWithContentDescription(getString(Res.string.app_name)).getBoundsInRoot()
    val chats = onNodeWithContentDescription(getString(Res.string.destination_chats)).getBoundsInRoot()
    val library = onNodeWithContentDescription(getString(Res.string.destination_library)).getBoundsInRoot()
    val settings = onNodeWithContentDescription(getString(Res.string.destination_settings)).getBoundsInRoot()
    assertTrue(mark.bottom <= chats.top, "the mark $mark runs into the first item $chats")
    assertTrue(chats.bottom <= library.top, "the items $chats and $library overlap")
    assertTrue(library.bottom <= settings.top, "the items $library and $settings overlap")
    assertTrue(mark.top > 0.dp, "the mark $mark touches the window's top")
    assertEquals(mark.top, WindowHeight - settings.bottom, "the rail's top and bottom edges match")
  }

  private val creatingLibrary: @Composable () -> Unit = {
    val navigator = LocalShellNavigator.current
    val create = TitleCreate(
      onClick = { navigator.push(Pushed) },
      label = Res.string.create,
      description = Res.string.create_title,
    )
    val content = TopLevelContent.Items(
      nothingPicked,
      TitleControls(create),
      scroll = rememberScrollState(),
    ) {}
    TopLevelScreen(Destination.Library, content)
  }

  @Test
  fun expandedShowsNothingPickedInTheDetailPaneWhileNothingIsPushed() = runComposeUiTest {
    val harness = showApp(1000.dp, library = creatingLibrary)
    onNode(inDetailPane(NOTHING_PICKED)).assertIsDisplayed()
    runOnIdle { harness.navigator.push(Pushed) }
    waitForIdle()
    onNodeWithText(NOTHING_PICKED).assertDoesNotExist()
  }

  @Test
  fun aListsGroupLabelLinesUpWithThePagesTitle() = runComposeUiTest {
    showApp(400.dp)
    onNodeWithText(getString(Res.string.destination_settings)).performClick()
    waitForIdle()

    val settings = onAllNodesWithText(getString(Res.string.destination_settings))
    val title = listOf(settings[0].getBoundsInRoot(), settings[1].getBoundsInRoot()).minBy { it.top }
    val label = onNodeWithText(getString(Res.string.settings_group_every_connection)).getBoundsInRoot()
    assertTrue(title.left > 0.dp, "the title $title touches the window's edge")
    assertEquals(title.left, label.left)
  }

  @Test
  fun createSitsInTheTitleRowBelowExpandedAndRunsItsAction() = runComposeUiTest {
    val harness = showApp(400.dp, library = creatingLibrary)
    onNodeWithContentDescription(getString(Res.string.create_title)).performClick()
    waitForIdle()
    onNodeWithText(PUSHED).assertIsDisplayed()
    assertEquals(listOf(Destination.Library.root, Pushed), harness.navigator.stack(Destination.Library))
  }

  @Test
  fun createSitsInTheTopBarOnExpanded() = runComposeUiTest {
    showApp(1000.dp, library = creatingLibrary)
    val create = onNodeWithContentDescription(getString(Res.string.create_title)).getBoundsInRoot()
    val title = onNodeWithText(getString(Res.string.destination_library)).getBoundsInRoot()
    val detailPane = onNodeWithTag(WORKBENCH_DETAIL_PANE_TAG).getBoundsInRoot()
    assertTrue(create.left >= title.right, "Create $create starts before the title $title ends")
    assertTrue(create.bottom <= detailPane.top, "Create $create reaches into the detail pane $detailPane")
  }

  private class OpeningLibrary {
    val pages = MutableSharedFlow<NavKey>(extraBufferCapacity = 1)
    val listening: Boolean get() = pages.subscriptionCount.value > 0

    val screen: @Composable () -> Unit = {
      val navigator = LocalShellNavigator.current
      WhileRootShown(Destination.Library) { pages.collect { navigator.push(it, Destination.Library) } }
      LibraryContent(LibraryState.Empty, LibraryActions(testLibraryBrowseActions()))
    }
  }

  @Test
  fun libraryOpensAPageWhileItsRootIsShown() = runComposeUiTest {
    val library = OpeningLibrary()
    val harness = showApp(400.dp, library = library.screen)
    waitForIdle()
    assertTrue(library.listening)
    runOnIdle { library.pages.tryEmit(Pushed) }
    waitForIdle()
    assertEquals(listOf(Destination.Library.root, Pushed), harness.navigator.stack(Destination.Library))
  }

  @Test
  fun libraryStopsListeningWhileItFadesOut() = runComposeUiTest {
    val library = OpeningLibrary()
    val harness = showApp(400.dp, library = library.screen)
    waitForIdle()
    mainClock.autoAdvance = false
    runOnIdle { harness.navigator.select(Destination.Chats) }
    mainClock.advanceTimeBy(SWITCH_MIDWAY_MILLIS)
    onNodeWithText(getString(Res.string.library_empty)).assertExists()
    assertFalse(library.listening, "Library still fading out counts as not shown")
  }

  @Test
  fun libraryStopsListeningAsAScreenSlidesOverIt() = runComposeUiTest {
    val library = OpeningLibrary()
    val harness = showApp(400.dp, library = library.screen)
    waitForIdle()
    mainClock.autoAdvance = false
    runOnIdle { harness.navigator.push(Pushed) }
    mainClock.advanceTimeBy(PUSH_MIDWAY_MILLIS)
    onNodeWithText(getString(Res.string.library_empty)).assertExists()
    assertFalse(library.listening, "Library sliding under a push counts as not shown")
  }

  @Test
  fun libraryKeepsListeningBesideTheDetailPane() = runComposeUiTest {
    val library = OpeningLibrary()
    val harness = showApp(1000.dp, library = library.screen)
    runOnIdle { harness.navigator.push(Pushed) }
    waitForIdle()
    assertTrue(library.listening, "the list pane is still on screen beside a pushed page")
  }

  private val nothingPicked = EmptyBlock(Res.drawable.ic_person_add, NOTHING_PICKED, PUSHED)

  private companion object {
    const val PUSHED = "pushed"
    const val NOTHING_PICKED = "nothing picked"
    const val SWITCH_MIDWAY_MILLIS = 100L
    const val PUSH_MIDWAY_MILLIS = 100L
    const val REORDER_KIND = "connections"
  }
}
