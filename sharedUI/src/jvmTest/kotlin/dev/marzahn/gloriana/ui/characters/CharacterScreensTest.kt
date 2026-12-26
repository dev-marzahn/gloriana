package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import dev.marzahn.gloriana.logic.assets.AssetHash
import dev.marzahn.gloriana.logic.characters.AssetSource
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterAsset
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.characters.DamagedAs
import dev.marzahn.gloriana.logic.characters.ImportFailure
import dev.marzahn.gloriana.logic.characters.KeptCardFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.files.ExportFailure
import dev.marzahn.gloriana.logic.files.ExportProblem
import dev.marzahn.gloriana.logic.search.CharacterSort
import dev.marzahn.gloriana.logic.testing.HeavyScreenshot
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.chats.StartChatButton
import dev.marzahn.gloriana.ui.components.PanelAudience
import dev.marzahn.gloriana.ui.files.ExportState
import dev.marzahn.gloriana.ui.folders.LibraryFilterState
import dev.marzahn.gloriana.ui.folders.testLibraryBrowseActions
import dev.marzahn.gloriana.ui.library.CharacterTile
import dev.marzahn.gloriana.ui.library.LibraryActions
import dev.marzahn.gloriana.ui.library.LibraryContent
import dev.marzahn.gloriana.ui.library.LibraryState
import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.navigation.LibraryPageFrom
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.character_card_details
import dev.marzahn.gloriana.ui.resources.character_dialogue
import dev.marzahn.gloriana.ui.resources.character_greetings
import dev.marzahn.gloriana.ui.resources.character_identity
import dev.marzahn.gloriana.ui.resources.character_lorebooks
import dev.marzahn.gloriana.ui.resources.character_profile
import dev.marzahn.gloriana.ui.resources.character_prompts
import dev.marzahn.gloriana.ui.resources.characters_error
import dev.marzahn.gloriana.ui.resources.create
import dev.marzahn.gloriana.ui.resources.create_import
import dev.marzahn.gloriana.ui.resources.create_janitor
import dev.marzahn.gloriana.ui.resources.create_title
import dev.marzahn.gloriana.ui.resources.create_write
import dev.marzahn.gloriana.ui.resources.delete_character_chats
import dev.marzahn.gloriana.ui.resources.delete_chats_too
import dev.marzahn.gloriana.ui.resources.delete_keep_chats
import dev.marzahn.gloriana.ui.resources.delete_part_assets
import dev.marzahn.gloriana.ui.resources.delete_this_character
import dev.marzahn.gloriana.ui.resources.delete_title
import dev.marzahn.gloriana.ui.resources.delete_unread_chats
import dev.marzahn.gloriana.ui.resources.delete_unread_failed
import dev.marzahn.gloriana.ui.resources.delete_unread_failed_detail
import dev.marzahn.gloriana.ui.resources.delete_unread_text
import dev.marzahn.gloriana.ui.resources.delete_unread_title
import dev.marzahn.gloriana.ui.resources.edit
import dev.marzahn.gloriana.ui.resources.export
import dev.marzahn.gloriana.ui.resources.field_assets
import dev.marzahn.gloriana.ui.resources.field_description
import dev.marzahn.gloriana.ui.resources.field_examples
import dev.marzahn.gloriana.ui.resources.field_greeting
import dev.marzahn.gloriana.ui.resources.field_main_prompt
import dev.marzahn.gloriana.ui.resources.field_nickname
import dev.marzahn.gloriana.ui.resources.field_optional
import dev.marzahn.gloriana.ui.resources.field_personality
import dev.marzahn.gloriana.ui.resources.field_post_history
import dev.marzahn.gloriana.ui.resources.field_pronouns
import dev.marzahn.gloriana.ui.resources.field_scenario
import dev.marzahn.gloriana.ui.resources.field_tags
import dev.marzahn.gloriana.ui.resources.greetings_tab_alternate_spoken
import dev.marzahn.gloriana.ui.resources.greetings_tab_first
import dev.marzahn.gloriana.ui.resources.import_background_refused
import dev.marzahn.gloriana.ui.resources.import_failed_some
import dev.marzahn.gloriana.ui.resources.import_importing
import dev.marzahn.gloriana.ui.resources.import_waiting
import dev.marzahn.gloriana.ui.resources.library_empty
import dev.marzahn.gloriana.ui.resources.more
import dev.marzahn.gloriana.ui.resources.new_character
import dev.marzahn.gloriana.ui.resources.not_saved_yet
import dev.marzahn.gloriana.ui.resources.page_error
import dev.marzahn.gloriana.ui.resources.pronoun_objective_spoken
import dev.marzahn.gloriana.ui.resources.pronoun_subjective_spoken
import dev.marzahn.gloriana.ui.resources.reason_damaged_png
import dev.marzahn.gloriana.ui.resources.reason_not_a_card
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.save_changes_first
import dev.marzahn.gloriana.ui.resources.search_failed_headline
import dev.marzahn.gloriana.ui.resources.start_chat
import dev.marzahn.gloriana.ui.setup.CharacterStep
import dev.marzahn.gloriana.ui.setup.CharacterStepActions
import dev.marzahn.gloriana.ui.setup.NameEntry
import dev.marzahn.gloriana.ui.setup.SetupCharacters
import dev.marzahn.gloriana.ui.setup.SetupFrameActions
import dev.marzahn.gloriana.ui.setup.SetupLibrary
import dev.marzahn.gloriana.ui.setup.SetupState
import dev.marzahn.gloriana.ui.setup.SetupStep
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.awaitNode
import dev.marzahn.gloriana.ui.testing.hasUnheardCopy
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.theme.DarkLookColors
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.LightLookColors
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.flowOf
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private const val PRIMARY_START = "primary start"

@OptIn(ExperimentalTestApi::class)
class CharacterScreensTest {
  private val phone = 400.dp
  private val desktop = 1100.dp

  private fun ComposeUiTest.show(width: Dp, content: @Composable () -> Unit) {
    setContent {
      Box(Modifier.size(width, 900.dp)) {
        GlorianaTheme(WidthClass.of(width)) { content() }
      }
    }
  }

  private fun tiles(vararg names: String) =
    names.mapIndexed { index, name -> CharacterTile(CharacterIds[index], name, avatarPath = null) }

  @HeavyUi
  @Test
  fun `an empty library offers Create`() = runComposeUiTest {
    var created = false
    val actions = LibraryActions(testLibraryBrowseActions(), onCreate = { created = true })
    show(phone) { LibraryContent(LibraryState.Empty, actions) }
    onNodeWithText(getString(Res.string.library_empty)).assertIsDisplayed()
    onNodeWithText(getString(Res.string.add)).performClick()
    assertTrue(created)
  }

  @HeavyUi
  @Test
  fun `a library that can't be read says so with Retry`() = runComposeUiTest {
    var retried = false
    val actions = LibraryActions(testLibraryBrowseActions(), onRetry = { retried = true })
    show(phone) { LibraryContent(LibraryState.CouldNotLoad, actions) }
    onNodeWithText(getString(Res.string.characters_error)).assertIsDisplayed()
    onNodeWithText(getString(Res.string.retry)).performClick()
    assertTrue(retried)
  }

  private val idle = LoadState.NotLoading(endOfPaginationReached = false)
  private val unreadable = LoadState.Error(IOException("unreadable"))

  private fun ComposeUiTest.showSearchFindingAda(pages: LoadStates, onRetrySearch: () -> Unit) {
    val found = flowOf(PagingData.from(tiles("Ada"), pages))
    val searching = LibraryFilterState(CharacterSort.NewestFirst, searchText = "a")
    show(phone) {
      LibraryContent(
        LibraryState.Shown(tiles("Ada"), ImportState(), otherImportRunning = false, filters = searching),
        actions = LibraryActions(testLibraryBrowseActions(onRetrySearch)),
        searchResults = found.collectAsLazyPagingItems(),
      )
    }
  }

  private suspend fun ComposeUiTest.searchFailureBounds(): DpRect {
    val failure = hasText(getString(Res.string.search_failed_headline), substring = true)
    awaitNode(failure)
    return onNode(failure).getBoundsInRoot()
  }

  @HeavyUi
  @Test
  fun `a search whose next page can't be read says so below its tiles with Retry`() = runComposeUiTest {
    var retried = false
    showSearchFindingAda(LoadStates(refresh = idle, prepend = idle, append = unreadable)) { retried = true }
    val note = searchFailureBounds()
    assertTrue(note.top >= onNodeWithText("Ada").getBoundsInRoot().bottom, "the note comes after the tiles")
    onNodeWithText(getString(Res.string.retry)).performClick()
    assertTrue(retried)
  }

  @HeavyUi
  @Test
  fun `a search whose previous page can't be read says so above its tiles with Retry`() = runComposeUiTest {
    var retried = false
    showSearchFindingAda(LoadStates(refresh = idle, prepend = unreadable, append = idle)) { retried = true }
    val note = searchFailureBounds()
    assertTrue(note.bottom <= onNodeWithText("Ada").getBoundsInRoot().top, "the note comes before the tiles")
    onNodeWithText(getString(Res.string.retry)).performClick()
    assertTrue(retried)
  }

  @HeavyUi
  @Test
  fun `the grid shows three tiles to a row on a phone and in the desktop list pane`() {
    listOf(phone, desktop).forEach { width ->
      runComposeUiTest {
        show(width) {
          LibraryContent(
            LibraryState.Shown(tiles("Ada", "Bo", "Cy", "Di"), ImportState(), otherImportRunning = false),
            LibraryActions(testLibraryBrowseActions()),
          )
        }
        val first = onNodeWithText("Ada").getBoundsInRoot()
        val third = onNodeWithText("Cy").getBoundsInRoot()
        val fourth = onNodeWithText("Di").getBoundsInRoot()
        assertEquals(first.top, third.top, "three to a row at $width")
        assertTrue(fourth.top > first.top, "the fourth starts the next row at $width")
      }
    }
  }

  @HeavyUi
  @Test
  fun `a tap on a tile reports its character`() = runComposeUiTest {
    var tapped: kotlin.uuid.Uuid? = null
    show(phone) {
      val actions = LibraryActions(testLibraryBrowseActions(), onTile = { tapped = it })
      LibraryContent(LibraryState.Shown(tiles("Ada"), ImportState(), otherImportRunning = false), actions = actions)
    }
    onNodeWithText("Ada").performClick()
    assertEquals(CharacterIds[0], tapped)
  }

  @HeavyUi
  @Test
  fun `running tiles say which file imports and which wait`() = runComposeUiTest {
    val running = listOf(
      RunningFile(1, "one.png", RunningStatus.Importing, 1, 2),
      RunningFile(2, "two.json", RunningStatus.Waiting, 2, 2),
    )
    show(phone) {
      LibraryContent(
        LibraryState.Shown(emptyList(), ImportState(running = running), otherImportRunning = false),
        LibraryActions(testLibraryBrowseActions()),
      )
    }
    onNodeWithText("one.png").assertIsDisplayed()
    onNodeWithText(getString(Res.string.import_importing)).assertIsDisplayed()
    onNodeWithText(getString(Res.string.import_waiting)).assertIsDisplayed()
    assertEquals(0, onAllNodesWithText(getString(Res.string.add)).fetchSemanticsNodes().size, "no Create tile")
  }

  @HeavyUi
  @Test
  fun `a refused background start shows its note above the running tiles`() = runComposeUiTest {
    val running = listOf(RunningFile(1, "one.png", RunningStatus.Importing, 1, 1))
    show(phone) {
      LibraryContent(
        LibraryState.Shown(emptyList(), ImportState(running), importRefused = true, otherImportRunning = false),
        LibraryActions(testLibraryBrowseActions()),
      )
    }
    onNodeWithText(getString(Res.string.import_background_refused)).assertIsDisplayed()
  }

  @HeavyUi
  @Test
  fun `a refused background start shows its note in the first setup's Character step`() = runComposeUiTest {
    val running = listOf(RunningFile(1, "one.png", RunningStatus.Importing, 1, 1))
    val state = SetupState.Shown(
      SetupStep.Character,
      SetupLibrary(connection = null, characters = SetupCharacters.None, personaName = null),
      ImportState(running),
      resumed = false,
      NameEntry(),
      picked = null,
      importRefused = true,
    )
    show(phone) {
      CharacterStep(state, {}, CharacterStepActions({}, {}, {}), SetupFrameActions({}, {}, {}))
    }
    onNodeWithText(getString(Res.string.import_background_refused)).assertIsDisplayed()
  }

  @HeavyUi
  @Test
  fun `failures are listed together above the grid`() = runComposeUiTest {
    val note = ImportNote.Failed(
      picked = 3,
      failures = listOf(
        FailedFile("broken.png", ImportFailure.Damaged(DamagedAs.Png)),
        FailedFile("notes.txt", ImportFailure.NotACharacterCard),
      ),
    )
    show(phone) {
      LibraryContent(
        LibraryState.Shown(tiles("Ada"), ImportState(note = note), otherImportRunning = false),
        LibraryActions(testLibraryBrowseActions()),
      )
    }
    onNodeWithText(getPluralString(Res.plurals.import_failed_some, 2, 2, 3)).assertIsDisplayed()
    onNodeWithText(getString(Res.string.reason_damaged_png, "broken.png")).assertIsDisplayed()
    onNodeWithText(getString(Res.string.reason_not_a_card, "notes.txt"), substring = true).assertIsDisplayed()
  }

  private val fullCharacter = character(
    fields = CharacterFields(
      name = "Tamsin",
      creator = "Wren",
      nickname = "Tam",
      characterVersion = "2",
      description = "A **sailor** from the coast.",
      firstMessage = "",
      alternateGreetings = listOf("Ahoy!"),
    ),
    tags = listOf("sea", "adventure"),
  )

  private fun shown(character: Character, export: ExportState? = null) = shownPage(character, export)

  private fun ComposeUiTest.top(text: String): Float =
    onAllNodesWithText(text).onFirst().fetchSemanticsNode().positionInRoot.y

  private suspend fun ComposeUiTest.sectionTop(title: StringResource, audience: PanelAudience): Float =
    onNode(isHeading() and hasContentDescription(getString(audience.spokenHeading, getString(title))))
      .fetchSemanticsNode().positionInRoot.y

  private fun SemanticsNodeInteraction.drawsAccent(): Boolean {
    val accents = setOf(LightLookColors.accent, DarkLookColors.accent)
    val pixels = captureToImage().toPixelMap()
    return (0 until pixels.width).any { x -> (0 until pixels.height).any { y -> pixels[x, y] in accents } }
  }

  private suspend fun optional(label: StringResource): String =
    getString(Res.string.field_optional, getString(label))

  @HeavyUi
  @Test
  fun `the page shows every field in order, empty ones too, ready to edit`() = runComposeUiTest {
    show(phone) { CharacterContent(shown(fullCharacter), PageActions()) }
    onNodeWithText("by Wren · version 2").assertIsDisplayed()
    val order = listOf(
      sectionTop(Res.string.character_identity, PanelAudience.Model),
      top(optional(Res.string.field_nickname)),
      top(optional(Res.string.field_pronouns)),
      sectionTop(Res.string.character_profile, PanelAudience.Model),
      top(optional(Res.string.field_description)),
      top(optional(Res.string.field_personality)),
      top(optional(Res.string.field_scenario)),
      sectionTop(Res.string.character_greetings, PanelAudience.Model),
      top(getString(Res.string.greetings_tab_first)),
      top(optional(Res.string.field_greeting)),
      sectionTop(Res.string.character_dialogue, PanelAudience.Model),
      top(optional(Res.string.field_examples)),
      sectionTop(Res.string.character_prompts, PanelAudience.Model),
      top(optional(Res.string.field_main_prompt)),
      top(optional(Res.string.field_post_history)),
      sectionTop(Res.string.character_lorebooks, PanelAudience.Model),
      sectionTop(Res.string.character_card_details, PanelAudience.Private),
      top(optional(Res.string.field_tags)),
    )
    assertEquals(order.sorted(), order)
    onNode(hasContentDescription(getString(Res.string.greetings_tab_alternate_spoken, 1))).assertExists()
    onNode(hasText("sea")).assertExists()
    onNode(hasText("adventure")).assertExists()
    onNodeWithContentDescription(getString(Res.string.pronoun_subjective_spoken, "char sub")).assertExists()
  }

  @HeavyUi
  @Test
  fun `set pronouns fill their fields`() = runComposeUiTest {
    val withPronouns = character(pronouns = Pronouns(subject = "she", objective = "her"))
    show(phone) { CharacterContent(shown(withPronouns), PageActions()) }
    onNodeWithContentDescription(getString(Res.string.pronoun_subjective_spoken, "char sub")).assert(hasText("she"))
    onNodeWithContentDescription(getString(Res.string.pronoun_objective_spoken, "char obj")).assert(hasText("her"))
  }

  @HeavyUi
  @Test
  fun `a saved page has no Edit button and Save stays off until something changes`() = runComposeUiTest {
    show(phone) { CharacterContent(shown(fullCharacter), PageActions()) }
    onAllNodesWithText(getString(Res.string.edit)).assertCountEquals(0)
    onNodeWithText(getString(Res.string.save)).assertIsNotEnabled()
  }

  @HeavyUi
  @Test
  fun `a changed copy turns Save on and Export waits for it`() = runComposeUiTest {
    val stored = shown(fullCharacter)
    val changed = stored.copy(
      session = CharacterSession(
        unsaved = unsavedCopyOf(stored.copy).edited(CharacterEdit.SetText(CharacterText.Name, "Tam")),
      ),
    )
    val intents = mutableListOf<CharacterIntent>()
    show(phone) { CharacterContent(changed, PageActions(onIntent = intents::add)) }
    onNodeWithText(getString(Res.string.save)).assertIsEnabled().performClick()
    assertEquals(listOf<CharacterIntent>(CharacterIntent.Save(LibraryPageFrom.Library)), intents)
    onNodeWithContentDescription(getString(Res.string.more)).performClick()
    onNodeWithText(getString(Res.string.save_changes_first)).assertIsDisplayed()
  }

  @HeavyUi
  @Test
  fun `a new page shows its placeholder name, Not saved yet, and no Start a chat`() = runComposeUiTest {
    show(phone) { CharacterContent(newPage(), PageActions()) }
    onNodeWithText(getString(Res.string.new_character)).assertIsDisplayed()
    onNodeWithText(getString(Res.string.not_saved_yet)).assertIsDisplayed()
    onAllNodesWithText(getString(Res.string.start_chat)).assertCountEquals(0)
    onAllNodesWithContentDescription(getString(Res.string.more)).assertCountEquals(0)
    onNodeWithText(getString(Res.string.save)).assertIsEnabled()
  }

  @HeavyUi
  @Test
  fun `a phone's page offers Start a chat beside Save and Export in More`() = runComposeUiTest {
    show(phone) { CharacterContent(shown(fullCharacter), PageActions()) }
    onNodeWithText(getString(Res.string.start_chat)).assertIsEnabled()
    onNodeWithContentDescription(getString(Res.string.more)).performClick()
    onNodeWithText(getString(Res.string.export)).assertIsDisplayed()
  }

  @HeavyScreenshot
  @Test
  fun `Start a chat is secondary on the page and primary elsewhere`() = runComposeUiTest {
    show(phone) {
      Column {
        Box(Modifier.testTag(PRIMARY_START)) { StartChatButton(fullCharacter.id) }
        CharacterContent(shown(fullCharacter), PageActions())
      }
    }
    val startChat = hasText(getString(Res.string.start_chat)) and hasClickAction()

    assertTrue(onNode(startChat and hasAnyAncestor(hasTestTag(PRIMARY_START))).drawsAccent())
    assertFalse(onNode(startChat and !hasAnyAncestor(hasTestTag(PRIMARY_START))).drawsAccent())
  }

  @HeavyUi
  @Test
  fun `a wide window's page offers Start a chat beside Save`() = runComposeUiTest {
    show(desktop) { CharacterContent(shown(fullCharacter), PageActions()) }
    onNodeWithText(getString(Res.string.start_chat)).assertIsEnabled()
    onNodeWithText(getString(Res.string.save)).assertIsDisplayed()
  }

  @HeavyUi
  @Test
  fun `a running export disables Export and says which file it writes`() = runComposeUiTest {
    show(phone) { CharacterContent(shown(fullCharacter, ExportState.Running("Tamsin.png")), PageActions()) }
    onNodeWithContentDescription(getString(Res.string.more)).performClick()
    onNode(hasText(getString(Res.string.export)) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Disabled))
      .assertExists()
    onNodeWithText("Exporting Tamsin.png…").assertIsDisplayed()
  }

  @HeavyUi
  @Test
  fun `an export that wasn't saved says why`() = runComposeUiTest {
    val problem = ExportProblem(ExportFailure.StorageFull, incompleteFileLeft = false)
    val failed = ExportState.NotSaved("Tamsin.png", problem)
    show(phone) { CharacterContent(shown(fullCharacter, failed), PageActions()) }
    onNodeWithText("Tamsin.png wasn't saved:", substring = true).assertIsDisplayed()
  }

  @HeavyUi
  @Test
  fun `an asset that shares the avatar's file is still listed among the other assets`() = runComposeUiTest {
    val avatar = AssetHash("a".repeat(64))
    val sharesAvatarFile = CharacterAsset("emotion", "joy", "png", AssetSource.Stored(avatar))
    val linked = CharacterAsset("background", "hall", "png", AssetSource.Uri("https://example.com/hall.png"))
    val withAvatar = character().copy(avatar = avatar, assets = listOf(sharesAvatarFile, linked))
    show(phone) { CharacterContent(shown(withAvatar), PageActions()) }
    onNodeWithText(getString(Res.string.field_assets)).assertExists()
    onNodeWithText("joy").assertExists()
    onNodeWithText("hall").assertExists()
  }

  @HeavyUi
  @Test
  fun `with no avatar every asset is listed`() = runComposeUiTest {
    val stored = CharacterAsset("emotion", "joy", "png", AssetSource.Stored(AssetHash("b".repeat(64))))
    val linked = CharacterAsset("background", "hall", "png", AssetSource.Uri("https://example.com/hall.png"))
    show(phone) { CharacterContent(shown(character().copy(assets = listOf(stored, linked))), PageActions()) }
    onNodeWithText("joy").assertExists()
    onNodeWithText("hall").assertExists()
  }

  @HeavyUi
  @Test
  fun `the delete confirmation counts every stored asset besides the avatar`() = runComposeUiTest {
    val stored = listOf("joy", "anger").mapIndexed { index, name ->
      CharacterAsset("emotion", name, "png", AssetSource.Stored(AssetHash("${index + 1}".repeat(64))))
    }
    val withAvatar = character().copy(avatar = AssetHash("a".repeat(64)), assets = stored)
    show(phone) {
      DeleteSheet(DeleteSubject.Read(withAvatar), DeleteState(DeleteProgress.Confirming), DeleteActions({}, {}, {}))
    }
    onNodeWithText(getPluralString(Res.plurals.delete_part_assets, 2, 2), substring = true).assertExists()
    onNodeWithText(getPluralString(Res.plurals.delete_keep_chats, 1, 1)).assertDoesNotExist()
  }

  @HeavyUi
  @Test
  fun `the delete confirmation of a Character whose card held a Lorebook names no Lorebook`() = runComposeUiTest {
    val withLorebook = character(kept = KeptCardFields(hasEmbeddedLorebook = true))
    show(phone) {
      DeleteSheet(DeleteSubject.Read(withLorebook), DeleteState(DeleteProgress.Confirming), DeleteActions({}, {}, {}))
    }
    onNodeWithText(getString(Res.string.delete_title, "Tamsin")).assertExists()
    onNodeWithText("Lorebook", substring = true).assertDoesNotExist()
  }

  @HeavyUi
  @Test
  fun `a Character with chats asks to keep or delete them, keeping them first`() = runComposeUiTest {
    var picked = ChatsOfDeletedCharacter.Keep
    show(phone) {
      val state = DeleteState(DeleteProgress.Confirming, DeleteImpact.LeavesChats(3), picked)
      DeleteSheet(DeleteSubject.Read(character()), state, DeleteActions({ picked = it }, {}, {}))
    }
    onNodeWithText(getPluralString(Res.plurals.delete_character_chats, 3, character().fields.name, 3)).assertExists()
    onNodeWithText(getPluralString(Res.plurals.delete_keep_chats, 3, 3)).assertIsSelected()
    onNodeWithText(getPluralString(Res.plurals.delete_chats_too, 3, 3)).performClick()
    assertEquals(ChatsOfDeletedCharacter.Delete, picked)
  }

  @HeavyUi
  @Test
  fun `a chat count that can't be read still asks, without the chats choice`() = runComposeUiTest {
    show(phone) {
      val state = DeleteState(DeleteProgress.Confirming, DeleteImpact.Unknown)
      DeleteSheet(DeleteSubject.Read(character()), state, DeleteActions({}, {}, {}))
    }
    onNodeWithText(getString(Res.string.delete_title, character().fields.name)).assertExists()
    onNodeWithText(getPluralString(Res.plurals.delete_chats_too, 1, 1)).assertDoesNotExist()
  }

  @HeavyUi
  @Test
  fun `a page that can't be read offers Retry and Delete`() = runComposeUiTest {
    val intents = mutableListOf<CharacterIntent>()
    show(phone) {
      val actions = PageActions(onIntent = intents::add)
      CharacterContent(CharacterPageState.CouldNotLoad(CharacterIds[0], DeleteState()), actions)
    }
    onNodeWithText(getString(Res.string.page_error), substring = true).assertIsDisplayed()
    onNodeWithText(getString(Res.string.retry)).performClick()
    onNodeWithContentDescription(getString(Res.string.delete_this_character)).performClick()
    assertEquals(listOf(CharacterIntent.ReloadUnreadPage, CharacterIntent.AskToDelete), intents)
  }

  @HeavyUi
  @Test
  fun `a failed delete from the Error page says so and offers Retry and Delete again`() = runComposeUiTest {
    val failed = CharacterPageState.CouldNotLoad(CharacterIds[0], DeleteState(DeleteProgress.Failed))
    show(phone) { CharacterContent(failed, PageActions()) }
    onNodeWithText(getString(Res.string.delete_unread_failed), substring = true).assertIsDisplayed()
    onNodeWithText(getString(Res.string.delete_unread_failed_detail), substring = true).assertIsDisplayed()
    onNodeWithText(getString(Res.string.page_error), substring = true).assertDoesNotExist()
    onNodeWithText(getString(Res.string.retry)).assertIsDisplayed()
    onNodeWithContentDescription(getString(Res.string.delete_this_character)).assertIsDisplayed()
  }

  @HeavyUi
  @Test
  fun `deleting a Character that can't be read asks without its name, counting its chats`() = runComposeUiTest {
    show(phone) {
      val state = DeleteState(DeleteProgress.Confirming, DeleteImpact.LeavesChats(2))
      DeleteSheet(DeleteSubject.Unread(CharacterIds[0]), state, DeleteActions({}, {}, {}))
    }
    onNodeWithText(getString(Res.string.delete_unread_title)).assertIsDisplayed()
    onNodeWithText(getString(Res.string.delete_unread_text)).assertIsDisplayed()
    onNodeWithText(getPluralString(Res.plurals.delete_unread_chats, 2, 2)).assertIsDisplayed()
    onNodeWithText(getPluralString(Res.plurals.delete_keep_chats, 2, 2)).assertIsSelected()
  }

  @HeavyUi
  @Test
  fun charactersTitleButtonReadsAddAndOpensItsThreeWays() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.importedCharacter("Ada")
      showApp(library)
      waitFor(tile("Ada"))

      val addTitle = getString(Res.string.create_title)
      val addLabel = getString(Res.string.add)
      val titleButton = hasContentDescription(addTitle) and hasClickAction()
      onNode(titleButton)
        .assertIsDisplayed()
        .assert(hasUnheardCopy(addLabel))
      onAllNodes(hasUnheardCopy(getString(Res.string.create))).assertCountEquals(0)

      onNode(titleButton).performClick()

      waitFor(hasText(addTitle))
      onNodeWithText(getString(Res.string.create_import)).assertIsDisplayed()
      onNodeWithText(getString(Res.string.create_write)).assertIsDisplayed()
      onNodeWithText(getString(Res.string.create_janitor)).assertIsDisplayed()
    }
  }

  @HeavyUi
  @Test
  fun emptyCharactersPrimaryReadsAdd() = runComposeUiTest {
    show(phone) { LibraryContent(LibraryState.Empty, LibraryActions(testLibraryBrowseActions())) }
    onNodeWithText(getString(Res.string.add)).assertIsDisplayed()
    onAllNodesWithText(getString(Res.string.create)).assertCountEquals(0)
  }
}
