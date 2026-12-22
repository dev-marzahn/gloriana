package dev.marzahn.gloriana.ui.personas

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.personas.PersonaWritePoint
import dev.marzahn.gloriana.logic.storage.ChatSetting
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.App
import dev.marzahn.gloriana.ui.components.IsSkeleton
import dev.marzahn.gloriana.ui.components.SkeletonWait
import dev.marzahn.gloriana.ui.lists.Listing
import dev.marzahn.gloriana.ui.lists.RowsShown
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.LocalShellNavigator
import dev.marzahn.gloriana.ui.navigation.Opening
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.back_to_personas
import dev.marzahn.gloriana.ui.resources.cancel
import dev.marzahn.gloriana.ui.resources.changes_not_saved
import dev.marzahn.gloriana.ui.resources.create_persona
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.delete_failed
import dev.marzahn.gloriana.ui.resources.delete_persona_chats
import dev.marzahn.gloriana.ui.resources.deleting
import dev.marzahn.gloriana.ui.resources.destination_library
import dev.marzahn.gloriana.ui.resources.discard
import dev.marzahn.gloriana.ui.resources.discard_new_persona
import dev.marzahn.gloriana.ui.resources.discard_persona_title
import dev.marzahn.gloriana.ui.resources.edit
import dev.marzahn.gloriana.ui.resources.library_kind_personas
import dev.marzahn.gloriana.ui.resources.library_kind_presets
import dev.marzahn.gloriana.ui.resources.lorebooks_not_loaded
import dev.marzahn.gloriana.ui.resources.make_default
import dev.marzahn.gloriana.ui.resources.more_for
import dev.marzahn.gloriana.ui.resources.not_made_default
import dev.marzahn.gloriana.ui.resources.not_saved
import dev.marzahn.gloriana.ui.resources.not_saved_storage
import dev.marzahn.gloriana.ui.resources.not_saved_storage_detail
import dev.marzahn.gloriana.ui.resources.not_saved_yet
import dev.marzahn.gloriana.ui.resources.persona_default_cant_delete
import dev.marzahn.gloriana.ui.resources.persona_delete_text_no_chats
import dev.marzahn.gloriana.ui.resources.persona_error
import dev.marzahn.gloriana.ui.resources.persona_no_name
import dev.marzahn.gloriana.ui.resources.persona_refused_default
import dev.marzahn.gloriana.ui.resources.personas_error
import dev.marzahn.gloriana.ui.resources.personas_nothing_picked
import dev.marzahn.gloriana.ui.resources.pronoun_subjective_spoken
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.save
import dev.marzahn.gloriana.ui.resources.saving
import dev.marzahn.gloriana.ui.resources.snack_deleted
import dev.marzahn.gloriana.ui.resources.snack_made_default_persona
import dev.marzahn.gloriana.ui.resources.snack_saved
import dev.marzahn.gloriana.logic.search.PersonaSort
import dev.marzahn.gloriana.ui.folders.LibraryBrowseState
import dev.marzahn.gloriana.ui.folders.LibraryFilterState
import dev.marzahn.gloriana.ui.testing.BackInput
import dev.marzahn.gloriana.ui.testing.InstallBackInput
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.assertEvenGutters
import dev.marzahn.gloriana.ui.testing.inDetailHeader
import dev.marzahn.gloriana.ui.testing.outsideDetailHeader
import dev.marzahn.gloriana.ui.testing.rememberUnstoredMoves
import dev.marzahn.gloriana.ui.theme.GlorianaTheme
import dev.marzahn.gloriana.ui.theme.WidthClass
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private const val WAIT_MILLIS = 10_000L

private val EXPANDED_WIDTH = 1200.dp
private val COMPACT_WIDTH = 400.dp
private val WINDOW_HEIGHT = 900.dp

private const val NAME_FIELD = 0
private const val DESCRIPTION_FIELD = 1

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class PersonaScreensTest {
  private val backInput = BackInput()

  private suspend fun ComposeUiTest.openPersonas(library: LiveLibrary, width: Dp = EXPANDED_WIDTH) {
    setContent {
      InstallBackInput(backInput)
      library.Show { Box(Modifier.size(width, WINDOW_HEIGHT)) { App() } }
    }
    val destination = getString(Res.string.destination_library)
    tap((hasText(destination) or hasContentDescription(destination)) and hasClickAction())
    tap(hasText(getString(Res.string.library_kind_personas)) and hasClickAction())
    waitFor(hasText(library.defaultPersona().fields.name))
    waitForIdle()
  }

  private suspend fun ComposeUiTest.openPersona(library: LiveLibrary, name: String, width: Dp = EXPANDED_WIDTH) {
    openPersonas(library, width)
    tap(hasText(name) and hasClickAction())
    waitFor(menuOf(name).inDetailHeader())
  }

  private suspend fun menuOf(name: String) = hasContentDescription(getString(Res.string.more_for, name))

  private suspend fun ComposeUiTest.waitForMenus(name: String, count: Int) {
    val menu = menuOf(name)
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(menu).fetchSemanticsNodes().size == count }
  }

  private suspend fun ComposeUiTest.waitForPage(name: String) = waitForMenus(name, count = 2)

  private suspend fun ComposeUiTest.pageMenu(name: String) {
    waitFor(menuOf(name).inDetailHeader())
    onNode(menuOf(name).inDetailHeader()).performClick()
  }

  private suspend fun ComposeUiTest.rowMenu(name: String) {
    waitFor(menuOf(name).outsideDetailHeader())
    onNode(menuOf(name).outsideDetailHeader()).performClick()
  }

  private suspend fun ComposeUiTest.tap(text: StringResource) = tap(hasText(getString(text)) and hasClickAction())

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performClick()
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.waitForNone(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isEmpty() }
  }

  private fun ComposeUiTest.type(field: Int, text: String) {
    val detailFields = hasSetTextAction() and !hasText("Search ", substring = true)
    waitFor(detailFields)
    onAllNodes(detailFields)[field].performTextReplacement(text)
  }

  private fun shown(text: String) = hasText(text, substring = true)

  @Test
  fun theListShowsEveryPersonaWithItsLabelAndMarksTheDefault() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.createdPersona("Wren", label = "Work")
      openPersonas(library)

      waitFor(hasText("Wren"))
      waitFor(hasText("Work"))
      waitFor(hasText(getString(Res.string.create_persona)) and hasClickAction())
    }
  }

  @Test
  fun theListStartsWithTheShippedDefaultAndANewPersonaJoinsTheEnd() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.createdPersona("Alba")
      openPersonas(library)

      waitFor(hasText("Alba"))
      val shippedTop = onAllNodes(hasText(library.defaultPersona().fields.name)).onFirst().fetchSemanticsNode()
      val albaTop = onAllNodes(hasText("Alba")).onFirst().fetchSemanticsNode()
      assertTrue(shippedTop.boundsInRoot.top < albaTop.boundsInRoot.top)
    }
  }

  @Test
  fun aSavedPersonaOpensReadyToEditWithSaveAloneAndItsMenus() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.createdPersona("Wren", label = "Work")
      openPersona(library, "Wren")

      waitForPage("Wren")
      onAllNodes(hasText(getString(Res.string.save)) and hasClickAction()).onFirst().assertIsNotEnabled()
      assertTrue(onAllNodes(hasContentDescription(getString(Res.string.edit))).fetchSemanticsNodes().isEmpty())
      assertTrue(onAllNodes(hasText(getString(Res.string.cancel))).fetchSemanticsNodes().isEmpty())
      waitFor(hasSetTextAction() and hasText("Wren"))
      waitFor(hasSetTextAction() and hasText("Work"))
    }
  }

  @Test
  fun aNewPersonaAsksForANameThenSavesAndStaysOpenToEdit() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPersonas(library)
      tap(Res.string.create_persona)
      waitFor(hasText(getString(Res.string.not_saved_yet)))
      onAllNodes(hasText(getString(Res.string.save)) and hasClickAction()).onFirst().assertIsEnabled()

      tap(Res.string.save)
      waitFor(hasText(getString(Res.string.persona_no_name)))
      type(NAME_FIELD, "Wren")
      waitForNone(hasText(getString(Res.string.persona_no_name)))
      tap(Res.string.save)

      waitFor(hasText(getString(Res.string.snack_saved, "Wren")))
      waitFor(menuOf("Wren").inDetailHeader())
      waitFor(hasSetTextAction() and hasText("Wren"))
      assertTrue(library.personas().any { it.fields.name == "Wren" })
    }
  }

  @Test
  fun anEditedPersonaSavesItsFieldsAndSaveTurnsOffAgain() = runComposeUiTest {
    LiveLibrary.use { library ->
      val wren = library.createdPersona("Wren")
      openPersona(library, "Wren")

      type(DESCRIPTION_FIELD, "A quiet archivist.")
      onAllNodes(hasText(getString(Res.string.save)) and hasClickAction()).onFirst().assertIsEnabled()
      tap(Res.string.save)

      waitFor(hasText(getString(Res.string.snack_saved, "Wren")))
      waitFor(hasText(getString(Res.string.save)) and hasClickAction() and isNotEnabled())
      val stored = library.personas().single { it.id == wren.id }
      assertEquals("A quiet archivist.", stored.fields.description)
    }
  }

  @Test
  fun typedPronounsSaveTrimmedWithThePersonaAndWhiteSpaceAloneEnablesNoSave() = runComposeUiTest {
    LiveLibrary.use { library ->
      val wren = library.createdPersona("Wren")
      openPersona(library, "Wren")
      val subject = hasContentDescription(getString(Res.string.pronoun_subjective_spoken, "sub"))
      waitFor(subject)

      onNode(subject).performTextReplacement("  ")
      waitFor(hasText(getString(Res.string.save)) and hasClickAction() and isNotEnabled())
      onNode(subject).performTextReplacement(" she ")
      tap(Res.string.save)

      waitFor(hasText(getString(Res.string.snack_saved, "Wren")))
      val stored = library.personas().single { it.id == wren.id }
      assertEquals(Pronouns(subject = "she"), stored.fields.pronouns)
    }
  }

  @Test
  fun aFailedSaveKeepsWhatWasTypedAndSaysSo() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.createdPersona("Wren")
      openPersona(library, "Wren")
      type(DESCRIPTION_FIELD, "Kept")
      library.failingWrite = PersonaWritePoint.UpdateRowWritten
      tap(Res.string.save)

      waitFor(shown(getString(Res.string.not_saved, "Wren")))
      waitFor(hasText("Kept"))
    }
  }

  @Test
  fun theAddRowsDashedBoxKeepsTheSameGutterOnBothSides() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPersonas(library, COMPACT_WIDTH)

      val box = onNode(hasText(getString(Res.string.create_persona)) and hasClickAction()).getBoundsInRoot()

      assertEvenGutters(DpRect(0.dp, 0.dp, COMPACT_WIDTH, WINDOW_HEIGHT), box, "the dashed box")
    }
  }

  @Test
  fun leavingANewPersonaWithANameAsksToDiscardIt() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPersonas(library, COMPACT_WIDTH)
      tap(Res.string.create_persona)
      type(NAME_FIELD, "Draft")
      runOnIdle { backInput.back() }

      waitFor(hasText(getString(Res.string.discard_persona_title)))
      waitFor(hasText(getString(Res.string.discard_new_persona, "Draft")))
      tap(Res.string.discard)

      waitForNone(hasText(getString(Res.string.not_saved_yet)))
      assertTrue(library.personas().none { it.fields.name == "Draft" })
    }
  }

  @Test
  fun anEmptyNewPersonaClosesWithoutAsking() = runComposeUiTest {
    LiveLibrary.use { library ->
      openPersonas(library, COMPACT_WIDTH)
      tap(Res.string.create_persona)
      waitFor(hasText(getString(Res.string.not_saved_yet)))
      runOnIdle { backInput.back() }

      waitForNone(hasText(getString(Res.string.not_saved_yet)))
      assertTrue(onAllNodes(hasText(getString(Res.string.discard_persona_title))).fetchSemanticsNodes().isEmpty())
    }
  }

  @Test
  fun makeDefaultMovesTheDefaultAndIsHiddenOnTheDefault() = runComposeUiTest {
    LiveLibrary.use { library ->
      val wren = library.createdPersona("Wren")
      openPersona(library, "Wren")
      pageMenu("Wren")
      tap(Res.string.make_default)

      waitFor(hasText(getString(Res.string.snack_made_default_persona, "Wren")))
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.defaultPersona().id == wren.id }
      pageMenu("Wren")
      waitFor(hasText(getString(Res.string.persona_default_cant_delete)))
      assertTrue(onAllNodes(hasText(getString(Res.string.make_default))).fetchSemanticsNodes().isEmpty())
      onAllNodes(hasText(getString(Res.string.delete)) and hasClickAction()).onFirst().assertIsNotEnabled()
    }
  }

  @Test
  fun theDeleteQuestionCountsTheChatsThatMoveToTheDefault() = runComposeUiTest {
    LiveLibrary.use { library ->
      val wren = library.createdPersona("Wren")
      library.chatsUsing[ChatSetting.Persona to wren.id] = 2
      val defaultName = library.defaultPersona().fields.name
      openPersona(library, "Wren")
      pageMenu("Wren")
      tap(Res.string.delete)

      waitFor(hasText(getPluralString(Res.plurals.delete_persona_chats, 2, 2, defaultName)))
      tap(Res.string.delete)

      waitFor(hasText(getString(Res.string.snack_deleted, "Wren")))
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.personas().none { it.id == wren.id } }
    }
  }

  @Test
  fun aPersonaNoChatUsesSaysSo() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.createdPersona("Wren")
      openPersona(library, "Wren")
      pageMenu("Wren")
      tap(Res.string.delete)

      waitFor(hasText(getString(Res.string.persona_delete_text_no_chats, "Wren")))
    }
  }

  @Test
  fun aPersonaMadeTheDefaultBeforeItsDeleteIsRefusedWithoutRetry() = runComposeUiTest {
    LiveLibrary.use { library ->
      val wren = library.createdPersona("Wren")
      openPersona(library, "Wren")
      pageMenu("Wren")
      tap(Res.string.delete)
      waitFor(hasText(getString(Res.string.delete)) and hasClickAction())
      runBlocking { library.personaRepository.makeDefault(wren.id) }
      tap(Res.string.delete)

      waitFor(shown(getString(Res.string.persona_refused_default, "Wren")))
      assertTrue(onAllNodes(hasText(getString(Res.string.retry))).fetchSemanticsNodes().isEmpty())
    }
  }

  @Test
  fun aPersonaPageLoadsOnAFreshViewModelStore() = runComposeUiTest {
    LiveLibrary.use { library ->
      val wren = library.createdPersona("Wren")
      showAlone(library) { PersonaScreen(PersonaRoute.Saved(wren.id)) }

      waitFor(hasContentDescription(getString(Res.string.more_for, "Wren")))
    }
  }

  @Test
  fun aNewPersonaPageShowsAtOnceOnAFreshViewModelStore() = runComposeUiTest {
    LiveLibrary.use { library ->
      showAlone(library) { PersonaScreen(PersonaRoute.New(Opening.fresh(UuidV7IdFactory))) }

      waitFor(hasText(getString(Res.string.not_saved_yet)))
    }
  }

  @Test
  fun theListShowsItsSkeletonOnlyAfterAShortWait() = runComposeUiTest {
    LiveLibrary.use { library ->
      mainClock.autoAdvance = false
      showAlone(library) {
        PersonasContent(
          Listing.Loading,
          LibraryBrowseState(LibraryFilterState(PersonaSort.YourOrder)),
          null,
          PersonasActions(),
          RowsShown.None,
          {},
          rememberUnstoredMoves(),
        )
      }

      onNode(SemanticsMatcher.keyIsDefined(IsSkeleton)).assertDoesNotExist()
      mainClock.advanceTimeBy(SkeletonWait.inWholeMilliseconds + 1)
      onNode(SemanticsMatcher.keyIsDefined(IsSkeleton)).assertExists()
    }
  }

  @Test
  fun aLoadingPageShowsItsSkeletonOnlyAfterAShortWait() = runComposeUiTest {
    LiveLibrary.use { library ->
      mainClock.autoAdvance = false
      showAlone(library) {
        PersonaPageContent(
          PersonaPageState.Loading,
          PersonaPageActions(onBack = {}, onIntent = {}, onAvatar = {}, onChooseAvatar = {}),
          remember { FocusRequester() },
        )
      }

      onNode(SemanticsMatcher.keyIsDefined(IsSkeleton)).assertDoesNotExist()
      mainClock.advanceTimeBy(SkeletonWait.inWholeMilliseconds + 1)
      onNode(SemanticsMatcher.keyIsDefined(IsSkeleton)).assertExists()
    }
  }

  @Test
  fun aListThatCouldNotLoadIsRetriedIntoItsPersonas() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.createdPersona("Wren")
      library.makeUnreadable("library_settings")
      setContent { library.Show { App() } }
      tap(hasContentDescription(getString(Res.string.destination_library)) and hasClickAction())
      tap(hasText(getString(Res.string.library_kind_personas)) and hasClickAction())

      waitFor(shown(getString(Res.string.personas_error)))
      library.makeReadableAgain("library_settings")
      tap(Res.string.retry)

      waitFor(hasText("Wren"))
      waitForNone(shown(getString(Res.string.personas_error)))
    }
  }

  @Test
  fun aPageThatCouldNotLoadIsRetriedIntoThePersona() = retriesAPageWithUnreadable("personas")

  @Test
  fun aPageThatCouldNotReadTheDefaultIsRetriedIntoThePersona() = retriesAPageWithUnreadable("library_settings")

  private fun retriesAPageWithUnreadable(table: String) = runComposeUiTest {
    LiveLibrary.use { library ->
      val wren = library.createdPersona("Wren")
      library.makeUnreadable(table)
      showAlone(library) { PersonaScreen(PersonaRoute.Saved(wren.id)) }

      waitFor(shown(getString(Res.string.persona_error)))
      library.makeReadableAgain(table)
      tap(Res.string.retry)

      waitFor(hasContentDescription(getString(Res.string.more_for, "Wren")))
    }
  }

  @Test
  fun aNewPageWhoseLorebooksCouldNotLoadSaysSoAndIsRetriedIntoTheEmptyPage() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.makeUnreadable("lorebooks")
      showAlone(library) { PersonaScreen(PersonaRoute.New(Opening.fresh(UuidV7IdFactory))) }

      waitFor(shown(getString(Res.string.lorebooks_not_loaded)))
      library.makeReadableAgain("lorebooks")
      tap(Res.string.retry)

      waitFor(hasText(getString(Res.string.not_saved_yet)))
      waitForNone(shown(getString(Res.string.lorebooks_not_loaded)))
    }
  }

  @Test
  fun aFailedMakeDefaultSaysSoAndIsRetried() = runComposeUiTest {
    LiveLibrary.use { library ->
      val wren = library.createdPersona("Wren")
      openPersona(library, "Wren")
      library.refuseChangesTo("library_settings")
      pageMenu("Wren")
      tap(Res.string.make_default)

      waitFor(shown(getString(Res.string.not_made_default, "Wren")))
      library.allowChangesAgain()
      tap(Res.string.retry)

      waitFor(hasText(getString(Res.string.snack_made_default_persona, "Wren")))
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.defaultPersona().id == wren.id }
    }
  }

  @Test
  fun aFailedDeleteSaysSoAndIsRetried() = runComposeUiTest {
    LiveLibrary.use { library ->
      val wren = library.createdPersona("Wren")
      openPersona(library, "Wren")
      library.failingWrite = PersonaWritePoint.DeleteRowRemoved
      pageMenu("Wren")
      tap(Res.string.delete)
      tap(Res.string.delete)

      waitFor(shown(getString(Res.string.delete_failed, "Wren")))
      library.failingWrite = null
      tap(Res.string.retry)
      tap(Res.string.delete)

      waitFor(hasText(getString(Res.string.snack_deleted, "Wren")))
      waitUntil(timeoutMillis = WAIT_MILLIS) { library.personas().none { it.id == wren.id } }
    }
  }

  @Test
  fun aSavingPersonaSaysSoAndCannotBeSavedOrEditedAgain() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.createdPersona("Wren")
      openPersona(library, "Wren")
      type(DESCRIPTION_FIELD, "Changed")
      library.writes.hold()
      tap(Res.string.save)

      waitFor(hasText(getString(Res.string.saving)))
      onAllNodes(hasText(getString(Res.string.saving)) and hasClickAction()).onFirst().assertIsNotEnabled()
      waitFor(hasText("Changed") and isNotEnabled())
      library.writes.release()

      waitFor(hasText(getString(Res.string.snack_saved, "Wren")))
    }
  }

  @Test
  fun aSaveRefusedForStorageSaysToFreeSpace() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.createdPersona("Wren")
      openPersona(library, "Wren")
      type(DESCRIPTION_FIELD, "Kept")
      library.storageFullAt = PersonaWritePoint.UpdateRowWritten
      tap(Res.string.save)

      waitFor(shown(getString(Res.string.not_saved_storage, "Wren")))
      waitFor(shown(getString(Res.string.not_saved_storage_detail)))
      waitFor(hasText("Kept"))
    }
  }

  @Test
  fun aDeletedPersonaClosesItsPageAndFocusMovesToTheNextRow() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.createdPersona("Wren")
      library.createdPersona("Wren Hale")
      openPersona(library, "Wren")
      pageMenu("Wren")
      tap(Res.string.delete)
      tap(Res.string.delete)

      waitFor(hasText(getString(Res.string.snack_deleted, "Wren")))
      waitForNone(hasContentDescription(getString(Res.string.more_for, "Wren")))
      waitUntil(timeoutMillis = WAIT_MILLIS) {
        onAllNodes(hasText("Wren Hale") and hasClickAction() and isFocused()).fetchSemanticsNodes().isNotEmpty()
      }
    }
  }

  @Test
  fun aDeletingPersonaSaysSoWithBothButtonsDisabled() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.createdPersona("Wren")
      openPersona(library, "Wren")
      pageMenu("Wren")
      tap(Res.string.delete)
      library.writes.hold()
      tap(Res.string.delete)

      waitFor(hasText(getString(Res.string.deleting)))
      onAllNodes(hasText(getString(Res.string.deleting)) and hasClickAction()).onFirst().assertIsNotEnabled()
      onAllNodes(hasText(getString(Res.string.cancel)) and hasClickAction()).onFirst().assertIsNotEnabled()
      library.writes.release()

      waitFor(hasText(getString(Res.string.snack_deleted, "Wren")))
    }
  }

  private suspend fun ComposeUiTest.changeWren(library: LiveLibrary, width: Dp = EXPANDED_WIDTH) {
    library.createdPersona("Wren")
    library.createdPersona("Alba")
    openPersona(library, "Wren", width)
    type(DESCRIPTION_FIELD, "Never kept")
  }

  private suspend fun ComposeUiTest.discardsWhenAsked() {
    waitFor(hasText(getString(Res.string.changes_not_saved, "Wren")))
    tap(Res.string.discard)
    waitForNone(hasText("Never kept"))
  }

  @Test
  fun leavingByThePageBackAsksAboutTheChanges() = runComposeUiTest {
    LiveLibrary.use { library ->
      changeWren(library, COMPACT_WIDTH)
      val back = getString(Res.string.back_to_personas)
      tap((hasText(back) or hasContentDescription(back)) and hasClickAction())

      discardsWhenAsked()
      waitFor(hasText(getString(Res.string.create_persona)) and hasClickAction())
    }
  }

  @Test
  fun leavingByTheBackEventEscapeSendsAsksAboutTheChanges() = runComposeUiTest {
    LiveLibrary.use { library ->
      changeWren(library, COMPACT_WIDTH)
      runOnIdle { backInput.back() }

      discardsWhenAsked()
    }
  }

  @Test
  fun leavingByTheKindPickerAsksAboutTheChanges() = runComposeUiTest {
    LiveLibrary.use { library ->
      changeWren(library)
      tap(hasText(getString(Res.string.library_kind_presets)) and hasClickAction())

      discardsWhenAsked()
    }
  }

  @Test
  fun leavingForAnotherRowAsksAboutTheChanges() = runComposeUiTest {
    LiveLibrary.use { library ->
      changeWren(library)
      tap(hasText("Alba") and hasClickAction())

      discardsWhenAsked()
      waitForPage("Alba")
    }
  }

  @Test
  fun afterADeleteOnExpandedWidthNothingIsPicked() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.createdPersona("Wren")
      openPersona(library, "Wren")
      pageMenu("Wren")
      tap(Res.string.delete)
      tap(Res.string.delete)

      waitFor(hasText(getString(Res.string.personas_nothing_picked)))
    }
  }

  @Test
  fun createOnExpandedWidthLeavesNoRowSelectedAndTheFirstSaveSelectsTheNewRow() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.createdPersona("Alba")
      openPersona(library, "Alba")
      waitFor(hasText("Alba") and isSelected())
      tap(Res.string.create_persona)
      waitFor(hasText(getString(Res.string.not_saved_yet)))

      waitForNone(hasText("Alba") and isSelected())
      type(NAME_FIELD, "Wren")
      tap(Res.string.save)

      waitFor(hasText("Wren") and isSelected())
    }
  }

  private fun ComposeUiTest.showAlone(library: LiveLibrary, content: @Composable () -> Unit) {
    val freshPageStore = object : ViewModelStoreOwner {
      override val viewModelStore = ViewModelStore()
    }
    setContent {
      library.Show {
        CompositionLocalProvider(
          LocalShellNavigator provides rememberShellNavigator(Destination.Library),
          LocalViewModelStoreOwner provides freshPageStore,
        ) {
          Box(Modifier.size(400.dp, 900.dp)) {
            GlorianaTheme(WidthClass.of(400.dp), content = content)
          }
        }
      }
    }
  }
}
