package dev.marzahn.gloriana.ui.lorebooks.entry

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.library.LibraryItemKind
import dev.marzahn.gloriana.logic.lorebook.CharacterFilter
import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.KeyLogic
import dev.marzahn.gloriana.logic.lorebook.Lorebook
import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import dev.marzahn.gloriana.logic.lorebook.LorebookSaveResult
import dev.marzahn.gloriana.logic.lorebook.ScanSource
import dev.marzahn.gloriana.logic.roles.PromptRole
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.tags.TagRepository
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.characters.fields.MACRO_ROW_TAG
import dev.marzahn.gloriana.ui.lorebooks.EditedLorebook
import dev.marzahn.gloriana.ui.lorebooks.LorebookCopy
import dev.marzahn.gloriana.ui.lorebooks.LorebookEdit
import dev.marzahn.gloriana.ui.lorebooks.LorebookRoute
import dev.marzahn.gloriana.ui.lorebooks.LorebookSessions
import dev.marzahn.gloriana.ui.lorebooks.entryRoute
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.close
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.discard
import dev.marzahn.gloriana.ui.resources.discard_title
import dev.marzahn.gloriana.ui.resources.library_kind_lorebooks
import dev.marzahn.gloriana.ui.resources.lorebook_add_entry
import dev.marzahn.gloriana.ui.resources.lorebook_entry_not_number
import dev.marzahn.gloriana.ui.resources.picker_back
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.testing.BackInput
import dev.marzahn.gloriana.ui.testing.InstallBackInput
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.WithoutSystemBars
import dev.marzahn.gloriana.ui.testing.backTo
import dev.marzahn.gloriana.ui.testing.heldClick
import dev.marzahn.gloriana.ui.testing.heldTyping
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.testing.setProgress
import dev.marzahn.gloriana.ui.testing.sliderNamed
import dev.marzahn.gloriana.ui.testing.sliderShowing
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L
private const val CHANCE = 40
private const val ATTEMPTS = 2

private val seeded = LorebookEntryFields(
  keys = listOf("anchor"),
  comment = "Docks",
  content = "The harbour smells of tar.",
  position = EntryPosition.AtDepth,
  depth = 4,
  order = 100,
  groupWeight = 90,
  scanDepth = 2,
  sticky = 3,
  cooldown = 5,
  delay = 6,
  delayUntilRecursion = 7,
  useProbability = false,
  automationId = "auto-1",
)

private fun everyFieldEdited(mara: Uuid) = seeded.copy(
  disabled = true,
  constant = true,
  keys = listOf("anchor", "pier"),
  comment = "Wharf",
  content = "Gulls circle the masts.",
  position = EntryPosition.Outlet,
  depth = 8,
  role = PromptRole.User,
  outletName = "harbour-outlet",
  order = 120,
  secondaryKeys = listOf("rope"),
  keyLogic = KeyLogic.NotAll,
  scanDepth = 12,
  caseSensitive = true,
  matchWholeWords = false,
  alsoScans = setOf(ScanSource.Scenario),
  useProbability = true,
  probability = CHANCE,
  ignoreBudget = true,
  excludeRecursion = true,
  preventRecursion = true,
  delayUntilRecursion = 9,
  group = "weather",
  groupOverride = true,
  groupWeight = 70,
  useGroupScoring = true,
  sticky = 13,
  cooldown = 15,
  delay = 16,
  characterFilter = CharacterFilter(listOf(mara), tags = listOf("sailor"), exclude = true),
  triggers = listOf("swipe"),
  automationId = "auto-2",
  vectorized = true,
)

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class LorebookEntryScreenTest {
  private val backInput = BackInput()

  private fun LiveLibrary.storedLorebook(): Lorebook = runBlocking {
    val lorebook = Lorebook(
      UuidV7IdFactory.newId(),
      name = "Harbour",
      global = false,
      entries = listOf(LorebookEntry(UuidV7IdFactory.newId(), seeded)),
    )
    assertIs<LorebookSaveResult.Saved>(koin.get<LorebookRepository>().create(lorebook, folderId = null))
    lorebook
  }

  private fun LiveLibrary.storedEntry(lorebook: Lorebook): LorebookEntryFields = runBlocking {
    checkNotNull(koin.get<LorebookRepository>().lorebook(lorebook.id).first()).entries.single().fields
  }

  private fun ComposeUiTest.showEntry(library: LiveLibrary, lorebook: Lorebook) {
    setContent {
      library.Show {
        CompositionLocalProvider(LocalShellNavigator provides rememberShellNavigator(Destination.Library)) {
          Box(Modifier.size(400.dp, 700.dp)) {
            GlorianaTheme(WidthClass.of(400.dp)) {
              WithoutSystemBars {
                LorebookEntryScreen(LorebookRoute(lorebook.id).entryRoute(lorebook.entries.single().id))
              }
            }
          }
        }
      }
    }
    waitFor(hasText("More settings"))
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.tapNth(matcher: SemanticsMatcher, index: Int = 0) {
    waitFor(matcher)
    onAllNodes(matcher)[index].performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    waitForIdle()
  }

  private fun ComposeUiTest.replace(shown: String, typed: String) {
    val field = hasSetTextAction() and hasText(shown)
    waitFor(field)
    onAllNodes(field).onFirst().performScrollTo().performTextReplacement(typed)
    waitForIdle()
  }

  private fun ComposeUiTest.addChip(placeholder: String, chip: String, index: Int = 0) {
    val field = hasSetTextAction() and hasText(placeholder)
    waitFor(field)
    onAllNodes(field)[index].performScrollTo().performTextReplacement(chip)
    onAllNodes(hasSetTextAction() and hasText(chip))[0].performImeAction()
    waitForIdle()
  }

  private fun ComposeUiTest.pick(shown: String, option: String) {
    tapNth(hasText(shown) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.DropdownList))
    tapNth(hasText(option) and hasClickAction())
  }

  private fun ComposeUiTest.pickCharacter(name: String, index: Int = 0) {
    tapNth(hasText("Pick a Character") and hasClickAction())
    waitFor(hasText("For", substring = true))
    tapNth(hasText(name) and hasClickAction(), index)
    waitForNone(hasText("All Characters", substring = true))
  }

  private fun toggle(title: String) = hasText(title) and isToggleable()

  private fun tab(label: String) = hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

  private fun ComposeUiTest.editEveryField() {
    tapNth(toggle("On"))
    tapNth(tab("Always"))
    addChip("Add a key", "pier")
    replace("Docks", "Wharf")
    onNode(hasContentDescription("Content") and hasSetTextAction()).performScrollTo()
      .performSemanticsAction(SemanticsActions.SetText) { val _ = it(AnnotatedString("Gulls circle the masts.")) }
    tapNth(tab("User"))
    replace("4", "8")
    replace("100", "120")
    pick("In the chat, at a depth", "Outlet")
    waitFor(hasText("Outlet name"))
    val outletName = hasSetTextAction() and hasText("") and !hasText("Add", substring = true)
    onNode(outletName).performScrollTo().performTextReplacement("harbour-outlet")
    tapNth(hasText("More settings") and hasClickAction())

    addChip("Add a key", "rope", index = 1)
    pick("And any of them", "Not all of them")
    replace("2", "12")
    tapNth(tab("Yes"), 0)
    tapNth(tab("No"), 1)
    tapNth(toggle("Scenario"))
    tapNth(toggle("Use the chance"))
    onNode(sliderNamed("Chance")).performScrollTo().setProgress(CHANCE.toFloat())
    tapNth(toggle("Ignore the budget"))
    tapNth(toggle("Not found by other entries"))
    tapNth(hasText("find other entries", substring = true) and isToggleable())
    replace("7", "9")
    addChip("Add a group", "weather")
    tapNth(toggle("Prioritise"))
    replace("90", "70")
    tapNth(tab("Yes"), 2)
    replace("3", "13")
    replace("5", "15")
    replace("6", "16")
    pickCharacter("Mara")
    tapNth(toggle("Leave them out instead"))
    addChip("Add a tag", "sailor")
    tapNth(toggle("Swipes"))
    replace("auto-1", "auto-2")
    tapNth(toggle("Vectorized"))
  }

  @Test
  fun everyFieldSavesAndReadsBack() = runComposeUiTest {
    LiveLibrary.use { library ->
      val mara = runBlocking {
        library.importedCharacter("Mara").also { id ->
          library.koin.get<TagRepository>().replaceTagNames(LibraryItemKind.Character, id, listOf("sailor"))
        }
      }
      val lorebook = library.storedLorebook()
      showEntry(library, lorebook)

      editEveryField()
      onAllNodes(toggle("On")).onFirst().assertIsNotDisplayed()
      onAllNodes(hasText("Save") and hasClickAction()).onFirst().assertIsDisplayed().performClick()

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.storedEntry(lorebook) != seeded }
      assertEquals(everyFieldEdited(mara), library.storedEntry(lorebook))
    }
  }

  @Test
  fun aPickKeepsItsCharacterApartFromOneOfTheSameNameAndThroughARename() = runComposeUiTest {
    LiveLibrary.use { library ->
      val older = runBlocking { library.importedCharacter("Ada") }
      val newer = runBlocking { library.importedCharacter("Ada") }
      val lorebook = library.storedLorebook()
      showEntry(library, lorebook)
      tapNth(hasText("More settings") and hasClickAction())

      pickCharacter("Ada", index = 1)
      tapNth(hasText("Pick a Character") and hasClickAction())
      waitFor(hasText("picked", substring = true))
      onAllNodes(hasText("Ada") and hasClickAction() and isEnabled()).assertCountEquals(1)
      val close = hasContentDescription(text(Res.string.close))
      tapUnscrolled(close or hasContentDescription(text(Res.string.picker_back)))
      waitForNone(hasText("All Characters", substring = true))
      library.renameCharacter(older, "Wren")
      waitFor(hasContentDescription("Remove Wren"))
      tapNth(hasText("Save") and hasClickAction())

      waitUntil(timeoutMillis = WAIT_MILLIS) { library.storedEntry(lorebook) != seeded }
      assertEquals(listOf(older), library.storedEntry(lorebook).characterFilter.characterIds)
      assertFalse(newer in library.storedEntry(lorebook).characterFilter.characterIds)
    }
  }

  @Test
  fun contentListsItsMacrosWhileFocusedInsertsOneAtTheCaretAndHasAPreview() = runComposeUiTest {
    LiveLibrary.use { library ->
      val lorebook = library.storedLorebook()
      showEntry(library, lorebook)
      val content = hasContentDescription("Content") and hasSetTextAction()
      onNode(content).performScrollTo().performSemanticsAction(SemanticsActions.RequestFocus)

      waitFor(hasTestTag(MACRO_ROW_TAG))
      onNode(hasContentDescription("Insert user, Your Persona's name")).performClick()

      waitFor(content and hasText("The harbour smells of tar.{{user}}"))
      onNode(hasContentDescription("Preview Content")).assertExists()
    }
  }

  @Test
  fun chanceReadsAsAPercentage() = runComposeUiTest {
    LiveLibrary.use { library ->
      val lorebook = library.storedLorebook()
      showEntry(library, lorebook)
      tapNth(hasText("More settings") and hasClickAction())
      tapNth(toggle("Use the chance"))
      onNode(sliderNamed("Chance")).performScrollTo().setProgress(CHANCE.toFloat())

      waitFor(sliderShowing("Chance", "$CHANCE%"))
      onNode(sliderNamed("Chance")).assert(hasContentDescription("Chance, 0 to 100%"))
      onNode(hasSetTextAction() and hasContentDescription("Chance") and hasText("$CHANCE")).assertExists()
    }
  }

  @Test
  fun aBadChanceStaysEditableWhileItIsCorrectedWithTheChanceOff() = runComposeUiTest {
    LiveLibrary.use { library ->
      showEntry(library, library.storedLorebook())
      tapNth(hasText("More settings") and hasClickAction())
      tapNth(toggle("Use the chance") and isOff())
      waitFor(toggle("Use the chance") and isOn())
      val amount = hasSetTextAction() and hasContentDescription("Chance")
      onNode(amount).performScrollTo().performTextReplacement("40x")
      waitFor(amount and hasText("40x"))
      tapNth(toggle("Use the chance") and isOn())
      waitFor(toggle("Use the chance") and isOff())

      onNode(amount).performTextReplacement("6")
      waitFor(amount and hasText("6"))
      onNode(amount).assertIsEnabled().performTextInput("0")

      waitFor(amount and hasText("60"))
      onNode(amount).assertIsEnabled()
    }
  }

  @Test
  fun removeTakesThePickedCharacterOff()= runComposeUiTest {
    LiveLibrary.use { library ->
      runBlocking { library.importedCharacter("Mara") }
      val lorebook = library.storedLorebook()
      showEntry(library, lorebook)
      tapNth(hasText("More settings") and hasClickAction())

      pickCharacter("Mara")
      tapNth(hasContentDescription("Remove Mara"))

      waitForNone(hasContentDescription("Remove Mara"))
    }
  }

  @Test
  fun aBadNumberStaysWhenAnEditPutsTheEntryBackAsSaved() = runComposeUiTest {
    LiveLibrary.use { library ->
      val lorebook = library.storedLorebook()
      showEntry(library, lorebook)

      replace("100", "12a")
      replace("Docks", "Docksx")
      replace("Docksx", "Docks")

      waitFor(hasSetTextAction() and hasText("12a"))
    }
  }

  @Test
  fun everyRefusedNumberTakesFocusBackToItsField() = runComposeUiTest {
    LiveLibrary.use { library ->
      showEntry(library, library.storedLorebook())
      replace("100", "12a")
      val refused = onNode(hasSetTextAction() and hasText("12a"))

      repeat(ATTEMPTS) {
        onNode(hasSetTextAction() and hasText("Docks")).requestFocus()
        refused.assertIsNotFocused()

        tapUnscrolled(backTo("Harbour"))
        refused.assertIsFocused()
      }
    }
  }

  @Test
  fun savingPutsTheStoredNumberBackInPlaceOfABadOne() = runComposeUiTest {
    LiveLibrary.use { library ->
      val lorebook = library.storedLorebook()
      showEntry(library, lorebook)

      replace("4", "4a")
      pick("In the chat, at a depth", "Outlet")
      tapNth(hasText("Save") and hasClickAction())
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.storedEntry(lorebook).position == EntryPosition.Outlet }
      pick("Outlet", "In the chat, at a depth")

      waitFor(hasSetTextAction() and hasText("4"))
      waitForNone(hasSetTextAction() and hasText("4a"))
    }
  }

  private fun assertChecksTheEntryAsLastEntered(pressed: SemanticsMatcher) = runComposeUiTest {
    LiveLibrary.use { library ->
      val lorebook = library.storedLorebook()
      val entry = lorebook.entries.single()
      val sessions = library.koin.get<LorebookSessions>()
      showEntry(library, lorebook)
      replace("4", "4a")
      pick("In the chat, at a depth", "Outlet")
      waitForNone(hasText("4a"))
      val press = heldClick(pressed and hasClickAction())

      runOnIdle {
        sessions.edit(
          EditedLorebook.Stored(lorebook.id),
          LorebookCopy(lorebook),
          LorebookEdit.SetEntry(entry.id, entry.fields.copy(comment = "Wharf")),
        )
        press()
      }

      waitFor(hasText(text(Res.string.lorebook_entry_not_number)))
      assertEquals(seeded, library.storedEntry(lorebook))
    }
  }

  @Test
  fun saveChecksTheDepthOfAnEntryJustPutBackInTheChat() =
    assertChecksTheEntryAsLastEntered(hasText(text(Res.string.save)))

  @Test
  fun backChecksTheDepthOfAnEntryJustPutBackInTheChat() = assertChecksTheEntryAsLastEntered(backTo("Harbour"))

  @Test
  fun changesMadeInOneTurnAllHold() = runComposeUiTest {
    LiveLibrary.use { library ->
      val lorebook = library.storedLorebook()
      val sessions = library.koin.get<LorebookSessions>()
      showEntry(library, lorebook)
      tapNth(hasText("More settings") and hasClickAction())
      val sources = listOf("Persona description", "Scenario").map { heldClick(toggle(it)) }
      val triggers = listOf("Replies", "Swipes").map { heldClick(toggle(it)) }
      val keys = heldTyping(hasSetTextAction() and hasText("Add a key"))
      val groups = heldTyping(hasSetTextAction() and hasText("Add a group"))

      runOnIdle {
        (sources + triggers).forEach { it() }
        listOf("pier,", "rope,").forEach(keys)
        listOf("weather,", "tide,").forEach(groups)
      }

      val unsaved = checkNotNull(sessions.current(EditedLorebook.Stored(lorebook.id)).unsaved)
      val fields = unsaved.draft.lorebook.entries.single().fields
      assertEquals(setOf(ScanSource.PersonaDescription, ScanSource.Scenario), fields.alsoScans)
      assertEquals(setOf("normal", "swipe"), fields.triggers.toSet())
      assertEquals(listOf("anchor", "pier", "rope"), fields.keys)
      assertEquals("weather,tide", fields.group)
    }
  }

  @Test
  fun aSaveStopsInputInTheEntryFieldsAndTakesBackALetterItRefused() = runComposeUiTest {
    LiveLibrary.use { library ->
      val lorebook = library.storedLorebook()
      val saves = library.koin.get<LorebookSessions>().saves(EditedLorebook.Stored(lorebook.id))
      showEntry(library, lorebook)
      replace("Docks", "Wharf")
      val typeInTheFocusedField = heldTyping(hasSetTextAction() and hasText("Wharf"))

      runOnIdle {
        assertNotNull(saves.start(ready = { _, _ -> true }))
        typeInTheFocusedField("Wharfs")
      }

      listOf("Wharf", "The harbour smells of tar.", "4", "100").forEach { pageText ->
        waitFor(isNotEnabled() and hasText(pageText))
      }
    }
  }

  @Test
  fun aSaveDisablesEverySwitchOfTheEntry() = runComposeUiTest {
    LiveLibrary.use { library ->
      val lorebook = library.storedLorebook()
      val saves = library.koin.get<LorebookSessions>().saves(EditedLorebook.Stored(lorebook.id))
      showEntry(library, lorebook)
      tapNth(hasText("More settings") and hasClickAction())
      replace("Docks", "Wharf")
      val switches = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)
      waitFor(switches and hasText("Vectorized") and isEnabled())

      runOnIdle { assertNotNull(saves.start(ready = { _, _ -> true })) }

      waitFor(switches and isNotEnabled())
      onAllNodes(switches and isEnabled()).assertCountEquals(0)
    }
  }

  @Test
  fun discardLeavesTheEntryAsItWas() = runComposeUiTest {
    LiveLibrary.use { library ->
      runBlocking {
        val mara = library.importedCharacter("Mara")
        library.koin.get<TagRepository>().replaceTagNames(LibraryItemKind.Character, mara, listOf("sailor"))
      }
      val lorebook = library.storedLorebook()
      openEntryInTheShell(library)

      editEveryField()
      back()
      waitFor(hasText(text(Res.string.lorebook_add_entry)))
      back()
      waitFor(hasText(text(Res.string.discard_title)))
      tapUnscrolled(hasText(text(Res.string.discard)) and hasClickAction())
      waitForNone(hasText(text(Res.string.lorebook_add_entry)))

      assertEquals(seeded, library.storedEntry(lorebook))
      tapNth(hasText("Harbour") and hasClickAction())
      tapNth(hasText("Docks") and hasClickAction())
      waitFor(hasText("More settings"))
      tapNth(hasText("More settings") and hasClickAction())
      listOf("Docks", "The harbour smells of tar.", "4", "100", "2", "90", "3", "5", "6", "7", "auto-1").forEach {
        waitFor(hasSetTextAction() and hasText(it))
      }
      waitForNone(hasText("Wharf"))
    }
  }

  private fun ComposeUiTest.openEntryInTheShell(library: LiveLibrary) {
    setContent {
      InstallBackInput(backInput)
      library.Show { Box(Modifier.size(400.dp, 900.dp)) { App() } }
    }
    val libraryLabel = text(Res.string.destination_library)
    tapUnscrolled((hasText(libraryLabel) or hasContentDescription(libraryLabel)) and hasClickAction())
    tapUnscrolled(hasText(text(Res.string.library_kind_lorebooks)) and hasClickAction())
    tapNth(hasText("Harbour") and hasClickAction())
    tapNth(hasText("Docks") and hasClickAction())
    waitFor(hasText("More settings"))
  }

  private fun ComposeUiTest.tapUnscrolled(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performClick()
    waitForIdle()
  }

  private fun ComposeUiTest.back() = runOnIdle { backInput.back() }

  private fun ComposeUiTest.waitForNone(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
  }

  private fun text(key: StringResource) = runBlocking { getString(key) }
}
