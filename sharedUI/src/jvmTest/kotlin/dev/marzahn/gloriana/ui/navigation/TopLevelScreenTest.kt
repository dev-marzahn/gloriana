package dev.marzahn.gloriana.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import dev.marzahn.gloriana.logic.lorebook.ListedLorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.logic.lorebook.LorebookPlaces
import dev.marzahn.gloriana.logic.personas.Persona
import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.logic.presets.PresetSummary
import dev.marzahn.gloriana.logic.regexscripts.storage.ListedRegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.characters.ImportState
import dev.marzahn.gloriana.ui.chats.ChatRow
import dev.marzahn.gloriana.ui.chats.ChatRowExcerpt
import dev.marzahn.gloriana.ui.chats.ChatRowPicture
import dev.marzahn.gloriana.ui.chats.ChatsActions
import dev.marzahn.gloriana.ui.chats.ChatsContent
import dev.marzahn.gloriana.ui.chats.ChatsState
import dev.marzahn.gloriana.ui.chats.rememberChatTimes
import dev.marzahn.gloriana.ui.components.ButtonSize
import dev.marzahn.gloriana.ui.components.EmptyBlock
import dev.marzahn.gloriana.ui.components.IsSkeleton
import dev.marzahn.gloriana.ui.components.SkeletonWait
import dev.marzahn.gloriana.ui.library.CharacterTile
import dev.marzahn.gloriana.ui.library.LibraryContent
import dev.marzahn.gloriana.ui.library.LibraryKindPicker
import dev.marzahn.gloriana.ui.library.LibraryState
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowsShown
import dev.marzahn.gloriana.ui.lorebooks.LorebooksActions
import dev.marzahn.gloriana.logic.search.LorebookSort
import dev.marzahn.gloriana.logic.search.PersonaSort
import dev.marzahn.gloriana.ui.folders.LibraryBrowseState
import dev.marzahn.gloriana.ui.folders.LibraryFilterState
import dev.marzahn.gloriana.ui.lorebooks.LorebooksContent
import dev.marzahn.gloriana.ui.personas.PersonaItem
import dev.marzahn.gloriana.ui.personas.PersonasActions
import dev.marzahn.gloriana.ui.personas.PersonasContent
import dev.marzahn.gloriana.ui.presets.PresetImportState
import dev.marzahn.gloriana.ui.presets.PresetsActions
import dev.marzahn.gloriana.ui.presets.PresetsContent
import dev.marzahn.gloriana.ui.presets.PresetsState
import dev.marzahn.gloriana.ui.regexscripts.RegexSetImportState
import dev.marzahn.gloriana.ui.regexscripts.RegexSetsActions
import dev.marzahn.gloriana.ui.regexscripts.RegexSetsContent
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.chats_start_new
import dev.marzahn.gloriana.ui.resources.connections_empty
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.create_lorebook
import dev.marzahn.gloriana.ui.resources.create_persona
import dev.marzahn.gloriana.ui.resources.create_preset
import dev.marzahn.gloriana.ui.resources.create_regex_set
import dev.marzahn.gloriana.ui.resources.create_title
import dev.marzahn.gloriana.ui.resources.destination_chats
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.destination_settings
import dev.marzahn.gloriana.ui.resources.done
import dev.marzahn.gloriana.ui.resources.ic_info_20
import dev.marzahn.gloriana.ui.resources.folder_all_presets
import dev.marzahn.gloriana.ui.resources.folder_new
import dev.marzahn.gloriana.ui.resources.library_kind_characters
import dev.marzahn.gloriana.ui.resources.library_kind_lorebooks
import dev.marzahn.gloriana.ui.resources.library_kind_personas
import dev.marzahn.gloriana.ui.resources.library_kind_presets
import dev.marzahn.gloriana.ui.resources.lorebooks_empty
import dev.marzahn.gloriana.ui.resources.reorder_hint
import dev.marzahn.gloriana.ui.resources.reorder_kind
import dev.marzahn.gloriana.ui.resources.tavo_import_row
import dev.marzahn.gloriana.ui.settings.ConnectionsList
import dev.marzahn.gloriana.ui.settings.SettingsActions
import dev.marzahn.gloriana.ui.settings.SettingsContent
import dev.marzahn.gloriana.ui.settings.SettingsState
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.testing.hasUnheardCopy
import dev.marzahn.gloriana.ui.testing.rememberUnstoredMoves
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class TopLevelScreenTest {
  private fun string(resource: StringResource, vararg args: Any): String = runBlocking { getString(resource, *args) }

  private fun presetRows(count: Int): List<PresetSummary> =
    List(count) { index -> PresetSummary(UuidV7IdFactory.newId(), "Preset ${index + 1}", entries = 4, entriesOn = 2) }

  private fun characterTiles(count: Int): List<CharacterTile> =
    List(count) { index -> CharacterTile(UuidV7IdFactory.newId(), "Character ${index + 1}", avatarPath = null) }

  private fun personaRows(count: Int): List<Persona> =
    List(count) { index -> Persona(UuidV7IdFactory.newId(), PersonaFields("Persona ${index + 1}")) }

  private fun lorebookRows(count: Int): List<ListedLorebook> = List(count) { index ->
    ListedLorebook(
      item = LorebookItem(UuidV7IdFactory.newId(), "Lorebook ${index + 1}", global = false, entryCount = 2),
      places = LorebookPlaces.Nowhere,
    )
  }

  private fun regexSetRows(count: Int): List<ListedRegexSet> = List(count) { index ->
    ListedRegexSet(
      set = RegexSet(id = UuidV7IdFactory.newId(), name = "Regex set ${index + 1}", scripts = emptyList()),
      chatCount = 0,
    )
  }

  private fun chatRows(count: Int): List<ChatRow> = List(count) { index ->
    val id = UuidV7IdFactory.newId()
    ChatRow(
      id = id,
      title = "Chat ${index + 1}",
      picture = ChatRowPicture.Of(id, "Chat ${index + 1}", avatarPath = null),
      excerpt = ChatRowExcerpt.NoMessages,
      status = null,
      activeAt = Instant.fromEpochMilliseconds(CHAT_EPOCH_MILLIS - index * 1000L),
    )
  }

  private fun loadedPresetsState(presets: List<PresetSummary>) = PresetsState(
    listing = Listing.Loaded(presets, defaultId = presets.first().id),
    imports = PresetImportState(),
    otherImportRunning = false,
  )

  @Composable
  private fun TaggedKindPicker(selected: LibraryKind, edgePadding: Dp) {
    Box(Modifier.testTag(KIND_PICKER_TAG)) { LibraryKindPicker(selected, rememberScrollState(), edgePadding) {} }
  }

  private fun ComposeUiTest.show(
    widthClass: WidthClass,
    width: Dp,
    height: Dp = PHONE_HEIGHT,
    panes: WorkbenchPanes? = null,
    content: @Composable () -> Unit,
  ) {
    val navigator = ShellNavigator(
      Destination.entries.associateWith { mutableListOf(it.root) },
      mutableStateOf(Destination.Library),
      mutableStateOf(LibraryKind.Presets),
    )
    setContent {
      CompositionLocalProvider(
        LocalShellNavigator provides navigator,
        LocalWorkbenchPanes provides panes,
      ) {
        GlorianaTheme(widthClass) {
          WithoutSystemBars {
            Box(Modifier.size(width, height)) { content() }
          }
        }
      }
    }
  }

  @Test
  fun tapsBetweenNewFolderAndCreateActivateTheNearerTitleAction() = runComposeUiTest {
    val taps = mutableListOf<String>()
    show(WidthClass.Compact, PHONE_WIDTH) {
      TitleActions(
        create = TitleCreate({ taps.add("create") }, Res.string.create, Res.string.create_preset),
        reorder = null,
        size = ButtonSize.Regular,
        onNewFolder = { taps.add("folder") },
      )
    }
    val folder = onNodeWithContentDescription(string(Res.string.folder_new))
    val create = onNodeWithContentDescription(string(Res.string.create_preset))
    fun createFill() = create.captureToImage().toPixelMap().let { it[it.width - 6, it.height / 2] }
    val resting = createFill()
    folder.performTouchInput {
      click(center.copy(x = center.x + 20.dp.toPx()))
      down(center.copy(x = center.x + 28.dp.toPx()))
    }
    val pressedFromGap = createFill()
    folder.performTouchInput { up() }
    waitForIdle()
    assertEquals(listOf("folder", "create"), taps)
    create.performTouchInput { down(center) }
    assertTrue(pressedFromGap != resting, "pressing in the gap highlights Create")
    assertEquals(createFill(), pressedFromGap)
    create.performTouchInput { up() }
    waitForIdle()
    assertEquals(listOf("folder", "create", "create"), taps)
  }

  @Test
  fun compactKeepsTitleActionsAndKindTabsPinnedWhileListScrollsToEndAndBack() = runComposeUiTest {
    val presets = presetRows(ITEM_COUNT)
    show(WidthClass.Compact, PHONE_WIDTH) {
      PresetsContent(
        state = loadedPresetsState(presets),
        actions = PresetsActions(),
        shown = RowsShown.None,
        kindPicker = { TaggedKindPicker(LibraryKind.Presets, it) },
        moves = rememberUnstoredMoves(),
      )
    }

    val titleText = string(Res.string.destination_library)
    val createLabel = string(Res.string.create_preset)
    val reorderLabel = string(Res.string.reorder_kind, string(Res.string.library_kind_presets))
    val lorebooksTab = string(Res.string.library_kind_lorebooks)

    val initialTitle = onNodeWithText(titleText).getBoundsInRoot()
    val initialCreate = onNodeWithContentDescription(createLabel).getBoundsInRoot()
    val initialReorder = onNodeWithContentDescription(reorderLabel).getBoundsInRoot()
    val initialPicker = onNodeWithTag(KIND_PICKER_TAG).getBoundsInRoot()
    val initialTab = onNodeWithText(lorebooksTab).getBoundsInRoot()
    val folderBar = onNodeWithText(string(Res.string.folder_all_presets)).getBoundsInRoot()
    val firstRow = onNodeWithText("Preset 1").getBoundsInRoot()
    val folder = onNodeWithContentDescription(string(Res.string.folder_new)).getBoundsInRoot()

    val folderCenter = (folder.left + folder.right) / 2
    assertEquals(40.dp, folderCenter - (initialReorder.left + initialReorder.right) / 2)
    val createFace = onNodeWithContentDescription(createLabel, useUnmergedTree = true).getBoundsInRoot()
    assertEquals(32.dp, createFace.left - folderCenter)
    assertEquals(24.dp, initialCreate.left - folderCenter)
    assertTrue(folderBar.top >= initialPicker.bottom + FIRST_ELEMENT_GAP, "folder bar below kind picker")
    assertTrue(firstRow.top >= folderBar.bottom, "first row sits below folder bar")
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()

    onNode(verticalScrollable).performScrollToNode(hasText("Preset $ITEM_COUNT"))
    waitForIdle()

    onNodeWithText("Preset $ITEM_COUNT").assertIsDisplayed()
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed()
    assertEquals(initialTitle, onNodeWithText(titleText).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialCreate, onNodeWithContentDescription(createLabel).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialReorder, onNodeWithContentDescription(reorderLabel).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialTab, onNodeWithText(lorebooksTab).assertIsDisplayed().getBoundsInRoot())

    onNode(verticalScrollable).performScrollToNode(hasText(string(Res.string.folder_all_presets)))
    waitForIdle()

    val folderBarBack = onNodeWithText(string(Res.string.folder_all_presets)).assertIsDisplayed().getBoundsInRoot()
    assertEquals(folderBar.top, folderBarBack.top, "folder bar back below kind picker")
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()
    assertEquals(initialTitle, onNodeWithText(titleText).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialCreate, onNodeWithContentDescription(createLabel).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialReorder, onNodeWithContentDescription(reorderLabel).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialTab, onNodeWithText(lorebooksTab).assertIsDisplayed().getBoundsInRoot())
  }

  @Test
  fun compactKeepsReorderHintAndDonePinnedWhileListScrolls() = runComposeUiTest {
    val presets = presetRows(ITEM_COUNT)
    show(WidthClass.Compact, PHONE_WIDTH) {
      PresetsContent(
        state = loadedPresetsState(presets),
        actions = PresetsActions(),
        shown = RowsShown.None,
        kindPicker = { TaggedKindPicker(LibraryKind.Presets, it) },
        moves = rememberUnstoredMoves(),
      )
    }

    val reorderLabel = string(Res.string.reorder_kind, string(Res.string.library_kind_presets))
    onNodeWithContentDescription(reorderLabel).performClick()
    waitForIdle()

    val doneText = string(Res.string.done)
    val hintText = string(Res.string.reorder_hint)
    val initialDone = onNodeWithText(doneText).assertIsDisplayed().getBoundsInRoot()
    val initialHint = onNodeWithText(hintText).assertIsDisplayed().getBoundsInRoot()
    val listTop = onNode(verticalScrollable).getBoundsInRoot().top
    val firstRow = onNodeWithText("Preset 1").getBoundsInRoot()

    assertEquals(FIRST_ELEMENT_GAP, listTop - initialHint.bottom, "list top gap below reorder hint")
    assertTrue(firstRow.top >= listTop, "first row sits inside list below reorder hint: $firstRow vs $listTop")

    onNode(verticalScrollable).performScrollToNode(hasText("Preset $ITEM_COUNT"))
    waitForIdle()

    onNodeWithText("Preset $ITEM_COUNT").assertIsDisplayed()
    assertEquals(initialDone, onNodeWithText(doneText).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialHint, onNodeWithText(hintText).assertIsDisplayed().getBoundsInRoot())
  }

  @Test
  fun compactKeepsHeaderPinnedWhileCharacterGridScrolls() = runComposeUiTest {
    val tiles = characterTiles(ITEM_COUNT)
    show(WidthClass.Compact, PHONE_WIDTH) {
      LibraryContent(
        state = LibraryState.Shown(tiles, ImportState(), otherImportRunning = false),
        kindPicker = { TaggedKindPicker(LibraryKind.Characters, it) },
      )
    }

    val titleText = string(Res.string.destination_library)
    val createLabel = string(Res.string.create_title)
    val tabText = string(Res.string.library_kind_characters)

    val initialTitle = onNodeWithText(titleText).getBoundsInRoot()
    val initialCreate = onNodeWithContentDescription(createLabel).getBoundsInRoot()
    val initialPicker = onNodeWithTag(KIND_PICKER_TAG).getBoundsInRoot()
    val initialTab = onNodeWithText(tabText).getBoundsInRoot()
    val searchField = onNode(hasSetTextAction()).getBoundsInRoot()
    val firstTile = onNodeWithText("Character 1").getBoundsInRoot()

    assertEquals(FIRST_ELEMENT_GAP, searchField.top - initialPicker.bottom, "search field gap below kind picker")
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()
    assertTrue(firstTile.top > searchField.bottom, "first tile sits below search field")

    onNode(verticalScrollable).performScrollToNode(hasText("Character $ITEM_COUNT"))
    waitForIdle()

    onNodeWithText("Character $ITEM_COUNT").assertIsDisplayed()
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed()
    assertEquals(initialTitle, onNodeWithText(titleText).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialCreate, onNodeWithContentDescription(createLabel).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialTab, onNodeWithText(tabText).assertIsDisplayed().getBoundsInRoot())

    onNode(verticalScrollable).performScrollToNode(hasSetTextAction())
    waitForIdle()

    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()
  }

  @Test
  fun compactKeepsTitleActionsAndKindTabsPinnedWhilePersonasListScrolls() = runComposeUiTest {
    val personas = personaRows(ITEM_COUNT).map { PersonaItem(it, avatarPath = null) }
    show(WidthClass.Compact, PHONE_WIDTH) {
      PersonasContent(
        listing = Listing.Loaded(personas, defaultId = personas.first().id),
        browse = LibraryBrowseState(LibraryFilterState(PersonaSort.YourOrder), totalItems = personas.size),
        searchResults = null,
        actions = PersonasActions(),
        shown = RowsShown.None,
        kindPicker = { TaggedKindPicker(LibraryKind.Personas, it) },
        moves = rememberUnstoredMoves(),
      )
    }

    val titleText = string(Res.string.destination_library)
    val createLabel = string(Res.string.create_persona)
    val reorderLabel = string(Res.string.reorder_kind, string(Res.string.library_kind_personas))
    val initialTitle = onNodeWithText(titleText).getBoundsInRoot()
    val initialCreate = onNodeWithContentDescription(createLabel)
      .assert(hasUnheardCopy(string(Res.string.create)))
      .getBoundsInRoot()
    onAllNodes(hasUnheardCopy(string(Res.string.add))).assertCountEquals(0)
    val initialReorder = onNodeWithContentDescription(reorderLabel).getBoundsInRoot()
    val initialPicker = onNodeWithTag(KIND_PICKER_TAG).getBoundsInRoot()
    val searchField = onNode(hasSetTextAction()).getBoundsInRoot()
    val firstRow = onNodeWithText("Persona 1").getBoundsInRoot()

    assertEquals(FIRST_ELEMENT_GAP, searchField.top - initialPicker.bottom, "search field gap below kind picker")
    assertTrue(firstRow.top > searchField.bottom, "first persona sits below search field")
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()

    onNode(verticalScrollable).performScrollToNode(hasText("Persona $ITEM_COUNT"))
    waitForIdle()

    onNodeWithText("Persona $ITEM_COUNT").assertIsDisplayed()
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed()
    assertEquals(initialTitle, onNodeWithText(titleText).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialCreate, onNodeWithContentDescription(createLabel).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialReorder, onNodeWithContentDescription(reorderLabel).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialPicker, onNodeWithTag(KIND_PICKER_TAG).assertIsDisplayed().getBoundsInRoot())

    onNode(verticalScrollable).performScrollToNode(hasSetTextAction())
    waitForIdle()

    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()
  }

  @Test
  fun compactKeepsTitleActionsAndKindTabsPinnedWhileLorebooksListScrolls() = runComposeUiTest {
    val lorebooks = lorebookRows(ITEM_COUNT)
    show(WidthClass.Compact, PHONE_WIDTH) {
      LorebooksContent(
        listing = Listing.Loaded(lorebooks, defaultId = null),
        browse = LibraryBrowseState(LibraryFilterState(LorebookSort.NewestFirst), totalItems = lorebooks.size),
        searchResults = null,
        actions = LorebooksActions(),
        shown = RowsShown.None,
        kindPicker = { TaggedKindPicker(LibraryKind.Lorebooks, it) },
      )
    }

    val titleText = string(Res.string.destination_library)
    val createLabel = string(Res.string.create_lorebook)
    val initialTitle = onNodeWithText(titleText).getBoundsInRoot()
    val initialCreate = onNodeWithContentDescription(createLabel)
      .assert(hasUnheardCopy(string(Res.string.create)))
      .getBoundsInRoot()
    onAllNodes(hasUnheardCopy(string(Res.string.add))).assertCountEquals(0)
    val initialPicker = onNodeWithTag(KIND_PICKER_TAG).getBoundsInRoot()
    val searchField = onNode(hasSetTextAction()).getBoundsInRoot()
    val firstRow = onNodeWithText("Lorebook 1").getBoundsInRoot()

    assertEquals(FIRST_ELEMENT_GAP, searchField.top - initialPicker.bottom, "search field gap below kind picker")
    assertTrue(firstRow.top > searchField.bottom, "first lorebook sits below search field")
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()

    onNode(verticalScrollable).performScrollToNode(hasText("Lorebook $ITEM_COUNT"))
    waitForIdle()

    onNodeWithText("Lorebook $ITEM_COUNT").assertIsDisplayed()
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed()
    assertEquals(initialTitle, onNodeWithText(titleText).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialCreate, onNodeWithContentDescription(createLabel).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialPicker, onNodeWithTag(KIND_PICKER_TAG).assertIsDisplayed().getBoundsInRoot())

    onNode(verticalScrollable).performScrollToNode(hasSetTextAction())
    waitForIdle()

    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()
  }

  @Test
  fun compactKeepsTitleActionsAndKindTabsPinnedWhileRegexSetsListScrolls() = runComposeUiTest {
    val sets = regexSetRows(ITEM_COUNT)
    show(WidthClass.Compact, PHONE_WIDTH) {
      RegexSetsContent(
        listing = Listing.Loaded(sets, defaultId = null),
        importState = RegexSetImportState(),
        actions = RegexSetsActions(),
        shown = RowsShown.None,
        kindPicker = { TaggedKindPicker(LibraryKind.RegexSets, it) },
      )
    }

    val titleText = string(Res.string.destination_library)
    val createLabel = string(Res.string.create_regex_set)
    val initialTitle = onNodeWithText(titleText).getBoundsInRoot()
    val initialCreate = onNodeWithContentDescription(createLabel).getBoundsInRoot()
    val initialPicker = onNodeWithTag(KIND_PICKER_TAG).getBoundsInRoot()
    val firstRow = onNodeWithText("Regex set 1").getBoundsInRoot()

    assertEquals(FIRST_ELEMENT_GAP, firstRow.top - initialPicker.bottom, "first regex set below kind picker")
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()

    onNode(verticalScrollable).performScrollToNode(hasText("Regex set $ITEM_COUNT"))
    waitForIdle()

    onNodeWithText("Regex set $ITEM_COUNT").assertIsDisplayed()
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed()
    assertEquals(initialTitle, onNodeWithText(titleText).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialCreate, onNodeWithContentDescription(createLabel).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialPicker, onNodeWithTag(KIND_PICKER_TAG).assertIsDisplayed().getBoundsInRoot())

    onNode(verticalScrollable).performScrollToNode(hasText("Regex set 1"))
    waitForIdle()

    val firstRowBack = onNodeWithText("Regex set 1").assertIsDisplayed().getBoundsInRoot()
    assertEquals(FIRST_ELEMENT_GAP, firstRowBack.top - initialPicker.bottom, "first regex set back below picker")
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()
    assertEquals(initialTitle, onNodeWithText(titleText).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialCreate, onNodeWithContentDescription(createLabel).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialPicker, onNodeWithTag(KIND_PICKER_TAG).assertIsDisplayed().getBoundsInRoot())
  }

  @Test
  fun compactKeepsTitleAndCreatePinnedWhileChatsListScrolls() = runComposeUiTest {
    val chats = chatRows(ITEM_COUNT)
    show(WidthClass.Compact, PHONE_WIDTH) {
      ChatsContent(
        state = ChatsState.Loaded(chats),
        actions = ChatsActions({}, {}, {}, {}, {}, {}, {}),
        selected = null,
        times = rememberChatTimes(),
      )
    }

    val titleText = string(Res.string.destination_chats)
    val createLabel = string(Res.string.chats_start_new)
    val initialTitle = onNodeWithText(titleText).getBoundsInRoot()
    val initialCreate = onNodeWithContentDescription(createLabel)
      .assert(hasUnheardCopy(string(Res.string.create)))
      .getBoundsInRoot()
    onAllNodes(hasUnheardCopy(string(Res.string.add))).assertCountEquals(0)

    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()

    onNode(verticalScrollable).performScrollToNode(hasText("Chat $ITEM_COUNT"))
    waitForIdle()

    onNodeWithText("Chat $ITEM_COUNT").assertIsDisplayed()
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed()
    assertEquals(initialTitle, onNodeWithText(titleText).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialCreate, onNodeWithContentDescription(createLabel).assertIsDisplayed().getBoundsInRoot())

    onNode(verticalScrollable).performScrollToNode(hasSetTextAction())
    waitForIdle()

    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()
  }

  @Test
  fun compactChatsStartRightUnderThePinnedTitle() = runComposeUiTest {
    show(WidthClass.Compact, PHONE_WIDTH) { ChatsIn(ChatsState.Loaded(chatRows(1))) }
    val list = onNode(verticalScrollable).getBoundsInRoot()
    assertEquals(TITLE_ROW_HEIGHT + TITLE_ROW_BOTTOM_GAP, list.top)
    assertEquals(list.top, onNode(hasSetTextAction()).getBoundsInRoot().top)
  }

  @Test
  fun paneChatsStartAtOneGapUnderThePaneTopWhetherLoadedOrLoading() = runComposeUiTest {
    var state by mutableStateOf<ChatsState>(ChatsState.Loading)
    show(WidthClass.Expanded, WORKBENCH_WIDTH, panes = WorkbenchPanes(detailStack = emptyList())) { ChatsIn(state) }
    mainClock.advanceTimeBy(SkeletonWait.inWholeMilliseconds + 1)
    waitForIdle()
    val paneTop = onNode(verticalScrollable).getBoundsInRoot().top
    val skeleton = onNode(SemanticsMatcher.keyIsDefined(IsSkeleton)).getBoundsInRoot()
    assertEquals(FIRST_ELEMENT_GAP, skeleton.top - paneTop, "skeleton")

    state = ChatsState.Loaded(chatRows(1))
    waitForIdle()
    assertEquals(FIRST_ELEMENT_GAP, onNode(hasSetTextAction()).getBoundsInRoot().top - paneTop, "search field")
  }

  @Composable
  private fun ChatsIn(state: ChatsState) = ChatsContent(
    state = state,
    actions = ChatsActions({}, {}, {}, {}, {}, {}, {}),
    selected = null,
    times = rememberChatTimes(),
  )

  @Test
  fun compactKeepsTitlePinnedWhileSettingsListScrolls() = runComposeUiTest {
    show(WidthClass.Compact, PHONE_WIDTH, height = SHORT_PHONE_HEIGHT) {
      SettingsContent(
        state = SettingsState(ConnectionsList.Loaded(emptyList())),
        actions = SettingsActions(
          onOpen = {},
          onCreate = {},
          onIntent = {},
          onPickTavoBackup = {},
          onPickSillyTavern = {},
        ),
        selected = null,
        rows = RowsShown.None,
        moves = rememberUnstoredMoves(),
      )
    }

    val titleText = string(Res.string.destination_settings)
    val topRowText = string(Res.string.connections_empty)
    val bottomRowText = string(Res.string.tavo_import_row)
    val initialTitle = onNodeWithText(titleText).getBoundsInRoot()

    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()

    onNode(verticalScrollable).performScrollToNode(hasText(bottomRowText))
    waitForIdle()

    onNodeWithText(bottomRowText).assertIsDisplayed()
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed()
    assertEquals(initialTitle, onNodeWithText(titleText).assertIsDisplayed().getBoundsInRoot())

    onNode(verticalScrollable).performScrollToNode(hasText(topRowText))
    waitForIdle()

    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()
  }

  @Test
  fun compactLoadingStateSitsBelowPinnedHeader() = runComposeUiTest {
    show(WidthClass.Compact, PHONE_WIDTH) {
      LorebooksContent(
        listing = Listing.Loading,
        browse = LibraryBrowseState(LibraryFilterState(LorebookSort.NewestFirst)),
        searchResults = null,
        actions = LorebooksActions(),
        shown = RowsShown.None,
        kindPicker = { TaggedKindPicker(LibraryKind.Lorebooks, it) },
      )
    }
    mainClock.advanceTimeBy(SkeletonWait.inWholeMilliseconds + 1)
    waitForIdle()

    val picker = onNodeWithTag(KIND_PICKER_TAG).assertIsDisplayed().getBoundsInRoot()
    onNodeWithContentDescription(string(Res.string.create_lorebook))
      .assertIsDisplayed()
      .assert(hasUnheardCopy(string(Res.string.create)))
    onAllNodes(hasUnheardCopy(string(Res.string.add))).assertCountEquals(0)
    val skeleton = onNode(SemanticsMatcher.keyIsDefined(IsSkeleton)).assertIsDisplayed().getBoundsInRoot()
    assertEquals(FIRST_ELEMENT_GAP, skeleton.top - picker.bottom, "skeleton gap below kind picker")
  }

  @Test
  fun loadingCharactersStartTheirSkeletonsAtTheSharedGapUnderTheTabs() = runComposeUiTest {
    show(WidthClass.Compact, PHONE_WIDTH) {
      LibraryContent(LibraryState.Loading, kindPicker = { TaggedKindPicker(LibraryKind.Characters, it) })
    }

    val picker = onNodeWithTag(KIND_PICKER_TAG).getBoundsInRoot()
    val firstSkeleton = onAllNodes(SemanticsMatcher.keyIsDefined(IsSkeleton)).onFirst().getBoundsInRoot()
    assertEquals(FIRST_ELEMENT_GAP, firstSkeleton.top - picker.bottom)
  }

  @Test
  fun compactEmptyStateSitsBelowPinnedHeader() = runComposeUiTest {
    val emptyHeading = string(Res.string.lorebooks_empty)
    show(WidthClass.Compact, PHONE_WIDTH) {
      LorebooksContent(
        listing = Listing.Loaded(emptyList(), defaultId = null),
        browse = LibraryBrowseState(LibraryFilterState(LorebookSort.NewestFirst)),
        searchResults = null,
        actions = LorebooksActions(),
        shown = RowsShown.None,
        kindPicker = { TaggedKindPicker(LibraryKind.Lorebooks, it) },
      )
    }

    val picker = onNodeWithTag(KIND_PICKER_TAG).assertIsDisplayed().getBoundsInRoot()
    val empty = onNodeWithText(emptyHeading).assertIsDisplayed().getBoundsInRoot()
    assertTrue(empty.top > picker.bottom, "empty state sits below kind picker: $empty vs $picker")
  }

  @Test
  fun workbenchKeepsTopBarAndPaneLayoutUnchangedWhileListScrolls() = runComposeUiTest {
    val presets = presetRows(ITEM_COUNT)
    show(
      widthClass = WidthClass.Expanded,
      width = WORKBENCH_WIDTH,
      panes = WorkbenchPanes(detailStack = emptyList()),
    ) {
      PresetsContent(
        state = loadedPresetsState(presets),
        actions = PresetsActions(),
        shown = RowsShown.None,
        kindPicker = { TaggedKindPicker(LibraryKind.Presets, it) },
        moves = rememberUnstoredMoves(),
      )
    }

    val titleText = string(Res.string.destination_library)
    val createLabel = string(Res.string.create_preset)
    val tabText = string(Res.string.library_kind_presets)

    val initialTitle = onNodeWithText(titleText).getBoundsInRoot()
    val initialCreate = onNodeWithContentDescription(createLabel).getBoundsInRoot()
    val initialTab = onNodeWithText(tabText).getBoundsInRoot()
    val firstRow = onNodeWithText("Preset 1").getBoundsInRoot()

    assertTrue(initialTitle.bottom <= WORKBENCH_TOP_BAR_MAX, "title sits in top bar: $initialTitle")
    assertTrue(initialCreate.bottom <= WORKBENCH_TOP_BAR_MAX, "create sits in top bar: $initialCreate")
    assertTrue(initialTab.top >= initialTitle.bottom, "kind tabs sit below top bar: $initialTab")
    assertTrue(firstRow.top >= initialTab.bottom, "first row sits below kind tabs: $firstRow vs $initialTab")
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()

    onNode(verticalScrollable).performScrollToNode(hasText("Preset $ITEM_COUNT"))
    waitForIdle()

    onNodeWithText("Preset $ITEM_COUNT").assertIsDisplayed()
    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed()
    assertEquals(initialTitle, onNodeWithText(titleText).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialCreate, onNodeWithContentDescription(createLabel).assertIsDisplayed().getBoundsInRoot())
    assertEquals(initialTab, onNodeWithText(tabText).assertIsDisplayed().getBoundsInRoot())

    onNode(verticalScrollable).performScrollToNode(hasText(string(Res.string.folder_all_presets)))
    waitForIdle()

    onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertDoesNotExist()
  }

  private fun wrappedDetailEntry(key: NavKey, tag: String, observed: MutableList<Dp>): NavEntry<NavKey> =
    ScreenInsets(WindowInsets(0), WindowInsets(0)).wrap(
      KeyedEntry(
        key,
        NavEntry(key) {
          observed.add(LocalDetailColumnInset.current)
          Box(Modifier.fillMaxSize().testTag(tag))
        },
      ),
      depth = 0,
      containerTransitions = false,
    )

  @Test
  fun workbenchDetailPaneSuppliesColumnInsetForFullWidthEntriesAndZeroForNormalEntries() =
    runSkikoComposeUiTest(Size(WIDE_WORKBENCH_WIDTH.value, PHONE_HEIGHT.value), Density(1f)) {
      val fullWidthInsets = mutableListOf<Dp>()
      val normalInsets = mutableListOf<Dp>()
      val fullWidthEntry = wrappedDetailEntry(FullWidthTestKey, FULL_WIDTH_DETAIL_TAG, fullWidthInsets)
      val normalEntry = wrappedDetailEntry(NormalDetailTestKey, NORMAL_DETAIL_TAG, normalInsets)
      var detailStack by mutableStateOf<List<NavEntry<NavKey>>>(emptyList())
      val navigator = ShellNavigator(
        Destination.entries.associateWith { mutableListOf(it.root) },
        mutableStateOf(Destination.Library),
        mutableStateOf(LibraryKind.Presets),
      )
      setContent {
        CompositionLocalProvider(
          LocalShellNavigator provides navigator,
          LocalWorkbenchPanes provides WorkbenchPanes(detailStack = detailStack),
        ) {
          GlorianaTheme(WidthClass.Expanded) {
            WithoutSystemBars {
              Box(Modifier.size(WIDE_WORKBENCH_WIDTH, PHONE_HEIGHT)) {
                TopLevelScreen(
                  destination = Destination.Library,
                  content = TopLevelContent.Empty(EmptyBlock(Res.drawable.ic_info_20, "Empty", "Empty")),
                )
              }
            }
          }
        }
      }
      waitForIdle()

      detailStack = listOf(fullWidthEntry)
      waitForIdle()

      val paneWidth = onNodeWithTag(WORKBENCH_DETAIL_PANE_TAG).getBoundsInRoot().width
      val expectedInset = (paneWidth - DetailMaxWidth) / 2
      assertTrue(expectedInset > 0.dp, "wide workbench detail pane must exceed DetailMaxWidth: $paneWidth")
      assertEquals(expectedInset, fullWidthInsets.last())
      assertTrue(
        fullWidthInsets.all { it == expectedInset },
        "full-width entry should receive column inset immediately without jumping from 0: $fullWidthInsets",
      )
      assertEquals(paneWidth, onNodeWithTag(FULL_WIDTH_DETAIL_TAG).getBoundsInRoot().width)

      detailStack = listOf(normalEntry)
      waitForIdle()

      assertEquals(0.dp, normalInsets.last())
      assertTrue(normalInsets.all { it == 0.dp }, "normal entry should receive 0 inset: $normalInsets")
      assertEquals(DetailMaxWidth, onNodeWithTag(NORMAL_DETAIL_TAG).getBoundsInRoot().width)
    }

  private data object FullWidthTestKey : FullWidthDetailRoute

  private data object NormalDetailTestKey : NavKey

  private companion object {
    val verticalScrollable = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    const val KIND_PICKER_TAG = "kind-picker"
    const val FULL_WIDTH_DETAIL_TAG = "full-width-detail"
    const val NORMAL_DETAIL_TAG = "normal-detail"
    val PHONE_WIDTH = 400.dp
    val PHONE_HEIGHT = 700.dp
    val SHORT_PHONE_HEIGHT = 500.dp
    val WORKBENCH_WIDTH = 1000.dp
    val WIDE_WORKBENCH_WIDTH = 1331.dp
    val WORKBENCH_TOP_BAR_MAX = 48.dp
    val FIRST_ELEMENT_GAP = 12.dp
    val TITLE_ROW_HEIGHT = 48.dp
    val TITLE_ROW_BOTTOM_GAP = 8.dp
    const val ITEM_COUNT = 30
    const val CHAT_EPOCH_MILLIS = 1_700_000_000_000L
  }
}
