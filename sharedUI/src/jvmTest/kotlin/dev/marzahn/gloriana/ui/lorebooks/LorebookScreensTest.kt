package dev.marzahn.gloriana.ui.lorebooks

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import dev.marzahn.gloriana.logic.characters.DesktopExportDestination
import dev.marzahn.gloriana.logic.files.ExportFailure
import dev.marzahn.gloriana.logic.files.ExportProblem
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.ListedLorebook
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.logic.lorebook.LorebookPlaces
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.components.IsSkeleton
import dev.marzahn.gloriana.ui.components.SkeletonWait
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.files.SaveTarget
import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.lists.ItemActivity
import dev.marzahn.gloriana.ui.lists.ItemWork
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowsShown
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.library_kind_lorebooks
import dev.marzahn.gloriana.ui.resources.everywhere_mark
import dev.marzahn.gloriana.ui.resources.export_again
import dev.marzahn.gloriana.ui.resources.exporting
import dev.marzahn.gloriana.ui.resources.lorebook_add_entry
import dev.marzahn.gloriana.ui.resources.lorebook_attached_to
import dev.marzahn.gloriana.ui.resources.lorebook_attached_to_nothing
import dev.marzahn.gloriana.ui.resources.lorebook_delete_attached
import dev.marzahn.gloriana.ui.resources.lorebook_delete_exported_by
import dev.marzahn.gloriana.ui.resources.lorebook_delete_exported_by_one
import dev.marzahn.gloriana.ui.resources.lorebook_delete_text
import dev.marzahn.gloriana.ui.resources.lorebook_entry_always
import dev.marzahn.gloriana.ui.resources.lorebook_entry_on_for
import dev.marzahn.gloriana.ui.resources.lorebook_error
import dev.marzahn.gloriana.ui.resources.lorebook_no_entries
import dev.marzahn.gloriana.ui.resources.lorebook_no_name
import dev.marzahn.gloriana.ui.resources.lorebooks_empty
import dev.marzahn.gloriana.ui.resources.lorebooks_error
import dev.marzahn.gloriana.ui.resources.lorebooks_nothing_picked
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.not_saved_storage
import dev.marzahn.gloriana.ui.resources.not_saved_yet
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.logic.search.LorebookSort
import dev.marzahn.gloriana.ui.folders.LibraryBrowseState
import dev.marzahn.gloriana.ui.folders.LibraryFilterState
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import java.nio.file.Files
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

private val PHONE = 400.dp
private val EXPANDED = 1200.dp
private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class LorebookScreensTest {
  private val harbor = Lorebook(
    Uuid.random(),
    "Old Harbor",
    global = false,
    entries = listOf(
      entry("Lighthouse", EntryPosition.AfterCharacter, order = 1),
      entry("Tides", EntryPosition.BeforeCharacter, order = 200),
      entry("Docks", EntryPosition.BeforeCharacter, order = 100, disabled = true),
    ),
  )

  private fun entry(name: String, position: EntryPosition, order: Int, disabled: Boolean = false) = LorebookEntry(
    Uuid.random(),
    LorebookEntryFields(
      keys = listOf(name.lowercase()),
      comment = name,
      position = position,
      order = order,
      disabled = disabled,
    ),
  )

  private fun listed(lorebook: Lorebook, places: LorebookPlaces = LorebookPlaces.Nowhere) = ListedLorebook(
    LorebookItem(lorebook.id, lorebook.name, lorebook.global, lorebook.entries.size),
    places,
  )

  private fun stored(lorebook: Lorebook, session: LorebookSession = LorebookSession()) =
    LorebookPageState.Shown(LorebookRoute(lorebook.id), lorebook, LorebookPlaces.Nowhere, session)

  private val asking = ItemWork(ItemActivity.ConfirmingDelete(DeleteImpact.NoChats))

  private fun text(key: StringResource, vararg args: Any) = runBlocking { getString(key, *args) }

  private fun ComposeUiTest.showAlone(library: LiveLibrary, width: Dp = PHONE, content: @Composable () -> Unit) {
    val freshPageStore = object : ViewModelStoreOwner {
      override val viewModelStore = ViewModelStore()
    }
    setContent {
      library.Show {
        CompositionLocalProvider(
          LocalShellNavigator provides rememberShellNavigator(Destination.Library),
          LocalViewModelStoreOwner provides freshPageStore,
        ) {
          Box(Modifier.size(width, 900.dp)) {
            GlorianaTheme(WidthClass.of(width), content = content)
          }
        }
      }
    }
  }

  private fun ComposeUiTest.showList(library: LiveLibrary, listing: Listing<ListedLorebook>, width: Dp = PHONE) =
    showAlone(library, width) {
      val browse = LibraryBrowseState(
        LibraryFilterState(LorebookSort.NewestFirst),
        totalItems = (listing as? Listing.Loaded)?.items?.size ?: 0,
      )
      LorebooksContent(listing, browse, null, LorebooksActions(), RowsShown.None, {})
    }

  private fun ComposeUiTest.showPage(
    library: LiveLibrary,
    state: LorebookPageState,
    actions: LorebookPageActions = LorebookPageActions(),
  ) = showAlone(library) { LorebookPageContent(state, actions, remember { FocusRequester() }) }

  @Test
  fun `no Lorebooks offers Create`() = runComposeUiTest {
    LiveLibrary.use { library ->
      showList(library, Listing.Loaded(emptyList(), null))

      onNodeWithText(text(Res.string.lorebooks_empty)).assertExists()
      onNodeWithText(text(Res.string.create)).assertExists()
    }
  }

  @Test
  fun `a slow list shows its skeleton only after the wait`() = runComposeUiTest {
    LiveLibrary.use { library ->
      mainClock.autoAdvance = false
      showList(library, Listing.Loading)

      onNode(SemanticsMatcher.keyIsDefined(IsSkeleton)).assertDoesNotExist()
      mainClock.advanceTimeBy(SkeletonWait.inWholeMilliseconds + 1)
      onNode(SemanticsMatcher.keyIsDefined(IsSkeleton)).assertExists()
    }
  }

  @Test
  fun `a list that can't load offers Retry`() = runComposeUiTest {
    LiveLibrary.use { library ->
      showList(library, Listing.CouldNotLoad)

      onNodeWithText(text(Res.string.lorebooks_error), substring = true).assertExists()
      onNodeWithText(text(Res.string.retry)).assertExists()
    }
  }

  @Test
  fun `rows say how many entries and where each is attached, marking one active everywhere`() = runComposeUiTest {
    LiveLibrary.use { library ->
      val everywhere = harbor.copy(id = Uuid.random(), name = "Sky Isles", global = true)
      val attached = LorebookPlaces.Nowhere.copy(characters = listOf("Mira"), chats = 2)
      showList(library, Listing.Loaded(listOf(listed(harbor, attached), listed(everywhere)), null))

      onNodeWithText("Old Harbor").assertExists()
      onNodeWithText("3 entries · 1 Character and 2 chats").assertExists()
      onNodeWithText("Sky Isles").assertExists()
      onNodeWithText("3 entries").assertExists()
      onNodeWithText(text(Res.string.everywhere_mark)).assertExists()
      onNode(hasContentDescription(text(Res.string.more_for, "Old Harbor"))).assertExists()
    }
  }

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
    onAllNodes(matcher).onFirst().performClick()
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.openLorebooks(library: LiveLibrary) {
    setContent { library.Show { Box(Modifier.size(EXPANDED, 900.dp)) { App() } } }
    val destination = text(Res.string.destination_library)
    tap((hasText(destination) or hasContentDescription(destination)) and hasClickAction())
    tap(hasText(text(Res.string.library_kind_lorebooks)) and hasClickAction())
  }

  private fun LiveLibrary.stored(lorebook: Lorebook) =
    assertIs<LorebookSaveResult.Saved>(runBlocking { koin.get<LorebookRepository>().create(lorebook, folderId = null) })

  @Test
  fun `expanded width with nothing picked asks to pick a Lorebook, and a tapped row opens beside the list`() =
    runComposeUiTest {
      LiveLibrary.use { library ->
        library.stored(harbor)
        openLorebooks(library)

        waitFor(hasText(text(Res.string.lorebooks_nothing_picked)))
        tap(hasText("Old Harbor") and hasClickAction())
        waitFor(hasText(text(Res.string.lorebook_attached_to)))
        waitFor(hasText("Old Harbor") and isSelected())
      }
    }
  @Test
  fun `a new Lorebook says it isn't saved and has no Attached to row`() = runComposeUiTest {
    LiveLibrary.use { library ->
      val route = NewLorebookRoute(Opening.fresh(UuidV7IdFactory))
      val page = LorebookPageState.Shown(route, null, LorebookPlaces.Nowhere, LorebookSession.initial(route.edited))
      showPage(library, page)

      onNodeWithText(text(Res.string.not_saved_yet)).assertExists()
      onNodeWithText(text(Res.string.lorebook_attached_to)).assertDoesNotExist()
      onNodeWithText(text(Res.string.lorebook_no_entries)).assertExists()
      onNodeWithText(text(Res.string.lorebook_add_entry)).assertExists()
    }
  }

  @Test
  fun `a stored Lorebook attached nowhere says Nothing`() = runComposeUiTest {
    LiveLibrary.use { library ->
      showPage(library, stored(harbor))

      onNodeWithText(text(Res.string.lorebook_attached_to)).assertExists()
      onNodeWithText(text(Res.string.lorebook_attached_to_nothing)).assertExists()
      onNode(hasContentDescription(text(Res.string.more_for, "Old Harbor"))).assertExists()
    }
  }

  @Test
  fun `a slow page shows its skeleton only after the wait`() = runComposeUiTest {
    LiveLibrary.use { library ->
      mainClock.autoAdvance = false
      showPage(library, LorebookPageState.Loading)

      onNode(SemanticsMatcher.keyIsDefined(IsSkeleton)).assertDoesNotExist()
      mainClock.advanceTimeBy(SkeletonWait.inWholeMilliseconds + 1)
      onNode(SemanticsMatcher.keyIsDefined(IsSkeleton)).assertExists()
    }
  }

  @Test
  fun `a page that can't load offers Retry`() = runComposeUiTest {
    LiveLibrary.use { library ->
      var retried = false
      val actions = LorebookPageActions(onIntent = { retried = it == LorebookIntent.Retry })
      showPage(library, LorebookPageState.CouldNotLoad, actions)

      onNodeWithText(text(Res.string.lorebook_error), substring = true).assertExists()
      onNodeWithText(text(Res.string.retry)).performClick()
      assertTrue(retried)
    }
  }

  @Test
  fun `a save without a name asks for one`() = runComposeUiTest {
    LiveLibrary.use { library ->
      showPage(library, stored(harbor, LorebookSession(nameMissing = true)))

      onNodeWithText(text(Res.string.lorebook_no_name)).assertExists()
    }
  }

  @Test
  fun `a save that ran out of storage says so`() = runComposeUiTest {
    LiveLibrary.use { library ->
      showPage(library, stored(harbor, LorebookSession(notSaved = SaveFailure.Storage)))

      onNodeWithText(text(Res.string.not_saved_storage, "Old Harbor"), substring = true).assertExists()
    }
  }

  @Test
  fun `entries are listed by where they go, then by order`() = runComposeUiTest {
    LiveLibrary.use { library ->
      showPage(library, stored(harbor))

      val names = setOf("Docks", "Tides", "Lighthouse")
      val shown = onAllNodes(hasText("order", substring = true)).fetchSemanticsNodes().mapNotNull { row ->
        row.config.getOrElse(SemanticsProperties.Text) { emptyList() }.map { it.text }.firstOrNull(names::contains)
      }
      assertEquals(listOf("Docks", "Tides", "Lighthouse"), shown)
    }
  }

  @Test
  fun `an always-sent entry says so in place of its keys`() = runComposeUiTest {
    LiveLibrary.use { library ->
      val constant = LorebookEntry(Uuid.random(), LorebookEntryFields(comment = "Weather", constant = true))
      showPage(library, stored(harbor.copy(entries = listOf(constant))))

      onNodeWithText(text(Res.string.lorebook_entry_always)).assertExists()
    }
  }

  @Test
  fun `each entry's switch shows and sets whether it is sent`() = runComposeUiTest {
    LiveLibrary.use { library ->
      val intents = mutableListOf<LorebookIntent>()
      showPage(library, stored(harbor), LorebookPageActions(onIntent = { intents += it }))
      val docks = harbor.entries.single { it.fields.comment == "Docks" }

      onNode(hasContentDescription(text(Res.string.lorebook_entry_on_for, "Tides"))).performScrollTo().assertIsOn()
      onNode(hasContentDescription(text(Res.string.lorebook_entry_on_for, "Docks")))
        .performScrollTo()
        .assertIsOff()
        .performClick()

      assertEquals(listOf<LorebookIntent>(LorebookIntent.Edit(LorebookEdit.SetEntryOn(docks.id, true))), intents)
    }
  }

  @Test
  fun `tapping an entry opens it, and Add an entry adds one`() = runComposeUiTest {
    LiveLibrary.use { library ->
      var opened: Uuid? = null
      var added = false
      val actions = LorebookPageActions(onOpenEntry = { opened = it }, onAddEntry = { added = true })
      showPage(library, stored(harbor), actions)

      onNodeWithText("Tides").performScrollTo().performClick()
      onNodeWithText(text(Res.string.lorebook_add_entry)).performScrollTo().performClick()

      assertEquals(harbor.entries.single { it.fields.comment == "Tides" }.id, opened)
      assertTrue(added)
    }
  }

  @Test
  fun `the delete question counts entries, where it is attached and who exports it`() = runComposeUiTest {
    LiveLibrary.use { library ->
      val places = LorebookPlaces(listOf("Mira"), listOf("Wren"), chats = 0, exportedBy = listOf("Mira"))
      showAlone(library) {
        LorebookDeleteQuestion(asking, "Old Harbor", 3, places, {}, {})
      }

      val deleteText = runBlocking { getPluralString(Res.plurals.lorebook_delete_text, 3, "Old Harbor", 3) }
      onNodeWithText(deleteText).assertExists()
      onNodeWithText(text(Res.string.lorebook_delete_attached, "1 Character and 1 Persona")).assertExists()
      onNodeWithText(text(Res.string.lorebook_delete_exported_by_one, "Mira")).assertExists()
    }
  }

  @Test
  fun `the delete question counts Characters that export it when there are several`() = runComposeUiTest {
    LiveLibrary.use { library ->
      val places = LorebookPlaces.Nowhere.copy(exportedBy = listOf("Mira", "Tamsin"))
      showAlone(library) {
        LorebookDeleteQuestion(asking, "Old Harbor", 1, places, {}, {})
      }

      onNodeWithText(runBlocking { getPluralString(Res.plurals.lorebook_delete_exported_by, 2, 2) }).assertExists()
      onNodeWithText("attached", substring = true).assertDoesNotExist()
    }
  }

  private val exportFailed = ExportState.NotSaved(
    "Old Harbor.json",
    ExportProblem(ExportFailure.CantWrite, incompleteFileLeft = false),
  )

  @Test
  fun `a running export says Exporting with the file's name`() = runComposeUiTest {
    LiveLibrary.use { library ->
      showPage(library, stored(harbor).copy(export = ExportState.Running("Old Harbor.json")))

      onNodeWithText(text(Res.string.exporting, "Old Harbor.json")).assertExists()
    }
  }

  @Test
  fun `a failed export on the page offers Export again`() = runComposeUiTest {
    LiveLibrary.use { library ->
      var exported = false
      showPage(library, stored(harbor).copy(export = exportFailed), LorebookPageActions(onExport = { exported = true }))

      onNodeWithText(text(Res.string.export_again)).performScrollTo().performClick()
      assertTrue(exported)
    }
  }

  @Test
  fun `a failed export in the list offers Export again for its Lorebook`() = runComposeUiTest {
    LiveLibrary.use { library ->
      var exported: ListedLorebook? = null
      val actions = LorebooksActions(onExport = { exported = it })
      val listing = Listing.Loaded(listOf(listed(harbor)), null)
      showAlone(library) {
        LorebooksContent(
          listing,
          LibraryBrowseState(LibraryFilterState(LorebookSort.NewestFirst), totalItems = 1),
          null,
          actions,
          RowsShown.None,
          {},
          exports = mapOf(harbor.id to exportFailed),
        )
      }

      onNodeWithText(text(Res.string.export_again)).performClick()
      assertEquals(harbor.id, exported?.item?.id)
    }
  }

  @Test
  fun `export writes the stored Lorebook as World Info JSON`() = runComposeUiTest {
    LiveLibrary.use { library ->
      val repository = library.koin.get<LorebookRepository>()
      val id = UuidV7IdFactory.newId()
      assertIs<LorebookSaveResult.Saved>(runBlocking { repository.create(harbor.copy(id = id), folderId = null) })
      val target = Files.createTempFile("lorebook", ".json")

      library.koin.get<LorebookExports>().start(id, SaveTarget(DesktopExportDestination(target), "Old Harbor.json"))

      waitUntil(timeoutMillis = WAIT_MILLIS) { target.readText().contains("\"entries\"") }
      assertTrue(target.readText().contains("Lighthouse"))
    }
  }
}
