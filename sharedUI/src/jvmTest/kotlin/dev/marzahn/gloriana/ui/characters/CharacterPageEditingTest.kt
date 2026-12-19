package dev.marzahn.gloriana.ui.characters

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterSaves
import dev.marzahn.gloriana.logic.characters.CharacterWritePoint
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.prompt.macros.PronounOwner
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.navigation.PINNED_HEADER_SEPARATOR_TAG
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.add_alternate_greeting
import dev.marzahn.gloriana.ui.resources.changes_not_saved
import dev.marzahn.gloriana.ui.resources.add
import dev.marzahn.gloriana.ui.resources.create_write
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.delete_title
import dev.marzahn.gloriana.ui.resources.discard
import dev.marzahn.gloriana.ui.resources.field_alternate_greeting
import dev.marzahn.gloriana.ui.resources.field_creator_notes
import dev.marzahn.gloriana.ui.resources.library_empty
import dev.marzahn.gloriana.ui.resources.lorebooks_not_loaded
import dev.marzahn.gloriana.ui.resources.more
import dev.marzahn.gloriana.ui.resources.new_character
import dev.marzahn.gloriana.ui.resources.not_saved
import dev.marzahn.gloriana.ui.resources.remove_alternate_greeting
import dev.marzahn.gloriana.ui.resources.greeting_previous
import dev.marzahn.gloriana.ui.resources.greetings_move_alternate_earlier
import dev.marzahn.gloriana.ui.resources.retry
import dev.marzahn.gloriana.ui.resources.snack_deleted
import dev.marzahn.gloriana.ui.resources.snack_saved
import dev.marzahn.gloriana.ui.resources.start_chat
import dev.marzahn.gloriana.ui.resources.start_chat_start
import dev.marzahn.gloriana.ui.resources.start_chat_title
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.assertEachFieldShowsItsFormAboveAndItsMacroAsCodeBelow
import dev.marzahn.gloriana.ui.testing.assertEmptyFormsShowTheirExampleUnheardAndReadEmpty
import dev.marzahn.gloriana.ui.testing.assertPairsAtPhoneWidth
import dev.marzahn.gloriana.ui.testing.assertStacksAtLargeFontScale
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.testing.pronounField
import dev.marzahn.gloriana.ui.testing.tap
import org.jetbrains.compose.resources.getString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class CharacterPageEditingTest {
  private fun subject() = pronounField(PronounOwner.Character, PronounForm.Subjective)

  private fun objectForm() = pronounField(PronounOwner.Character, PronounForm.Objective)

  @Test
  fun emptyFormsShowTheirExampleUnheardAndReadEmptyWhileASetOneShowsItsValue() = runComposeUiTest {
    assertEmptyFormsShowTheirExampleUnheardAndReadEmpty(PronounOwner.Character)
  }

  @Test
  fun eachFieldShowsItsFormAboveAndItsCharacterMacroAsCodeBelow() = runComposeUiTest {
    assertEachFieldShowsItsFormAboveAndItsMacroAsCodeBelow(PronounOwner.Character)
  }

  @Test
  fun subjectAndObjectPairAtPhoneWidth() = runComposeUiTest {
    assertPairsAtPhoneWidth(PronounOwner.Character)
  }

  @Test
  fun theFieldsStackAtTheLargestFontScale() = runComposeUiTest {
    assertStacksAtLargeFontScale(PronounOwner.Character)
  }

  @Test
  fun editedFieldsSaveInOneWriteAndSaveTurnsOffAgain() = runComposeUiTest {
    LiveLibrary.use { library ->
      val ada = library.importedCharacter("Ada")
      openCharacter(library, "Ada")
      waitFor(saveButton() and isNotEnabled())

      type(nameField("Ada"), "Ada Lovelace")
      type(subject(), " she ")
      type(objectForm(), "her")
      tapPinned(saveButton() and isEnabled())

      waitFor(hasText(getString(Res.string.snack_saved, "Ada Lovelace")))
      waitFor(saveButton() and isNotEnabled())
      val saved = library.stored(ada)
      assertEquals("Ada Lovelace", saved.fields.name)
      assertEquals(Pronouns(subject = "she", objective = "her"), saved.pronouns)
    }
  }

  @Test
  fun greetingsAddReorderAndRemoveThenSave() = runComposeUiTest {
    LiveLibrary.use { library ->
      val ada = library.importedCharacter("Ada")
      openCharacter(library, "Ada")
      showAlternateGreetings(0)
      val addLabel = getString(Res.string.add_alternate_greeting)
      val add = (hasText(addLabel) or hasContentDescription(addLabel)) and hasClickAction()
      listOf("Ahoy", "Hello", "Hi").forEach { greeting ->
        tapOnPage(add)
        type(isFocused() and hasSetTextAction(), greeting)
      }
      tapOnPage(hasContentDescription(getString(Res.string.greetings_move_alternate_earlier, 3)))
      tapOnPage(hasContentDescription(getString(Res.string.greeting_previous)))
      tapOnPage(hasContentDescription(getString(Res.string.remove_alternate_greeting, 1)))
      tapPinned(saveButton() and isEnabled())

      waitFor(saveButton() and isNotEnabled())
      assertEquals(listOf("Hi", "Hello"), library.stored(ada).fields.alternateGreetings)
    }
  }

  @Test
  fun aGreetingHasAPreviewBesideItsLabel() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.importedCharacter("Ada", alternateGreetings = listOf("Ahoy"))
      openCharacter(library, "Ada")
      showAlternateGreetings(1)
      val greeting = getString(Res.string.field_alternate_greeting, 1)

      waitFor(hasContentDescription("Preview $greeting") and isEnabled())
    }
  }

  @Test
  fun saveDropsGreetingsLeftEmptyAndRenumbersTheRest() = runComposeUiTest {
    LiveLibrary.use { library ->
      val ada = library.importedCharacter("Ada", alternateGreetings = listOf("Ahoy", "Hello"))
      openCharacter(library, "Ada")
      showAlternateGreetings(2)
      tapOnPage(hasText("Ahoy") and hasSetTextAction())
      type(isFocused() and hasSetTextAction(), "")
      tapOnPage(hasContentDescription(getString(Res.string.add_alternate_greeting)) and hasClickAction())
      tapPinned(saveButton() and isEnabled())

      waitFor(saveButton() and isNotEnabled())
      assertEquals(listOf("Hello"), library.stored(ada).fields.alternateGreetings)
      waitForNo(hasContentDescription(getString(Res.string.field_alternate_greeting, 2)))
      waitFor(hasContentDescription(getString(Res.string.field_alternate_greeting, 1)) and hasText("Hello"))
    }
  }

  @Test
  fun aFailedSaveKeepsWhatWasTypedAndSaysSo() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.importedCharacter("Ada")
      openCharacter(library, "Ada")
      type(subject(), "she")
      library.failingWrite = CharacterWritePoint.EditRowWritten
      tapPinned(saveButton() and isEnabled())

      waitFor(hasText(getString(Res.string.not_saved, "Ada"), substring = true))
      waitFor(hasText("she"))
    }
  }

  @Test
  fun leavingWithUnsavedEditsAsksAndDiscardDropsThem() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.importedCharacter("Ada")
      library.importedCharacter("Bo")
      openCharacter(library, "Ada")
      type(subject(), "she")
      tap(tile("Bo"))

      waitFor(hasText(getString(Res.string.changes_not_saved, "Ada")))
      tap(hasText(getString(Res.string.discard)) and hasClickAction())
      tap(tile("Ada"))
      waitFor(saveButton() and isNotEnabled())
      onAllNodes(hasText("she")).assertCountEquals(0)
    }
  }

  @Test
  fun aCopyFollowsItsStoredRowWhenTheRowChangesElsewhere() = runComposeUiTest {
    LiveLibrary.use { library ->
      val ada = library.importedCharacter("Ada")
      openCharacter(library, "Ada")
      type(subject(), "she")
      waitFor(saveButton() and isEnabled())

      val loaded = CharacterDraft.of(library.stored(ada))
      library.koin.get<CharacterSaves>().save(ada, loaded, loaded.copy(pronouns = Pronouns(subject = "she")))

      waitFor(saveButton() and isNotEnabled())
      waitFor(hasText("she"))
    }
  }

  @Test
  fun deletingTheCharacterDropsUnsavedEditsWithoutAsking() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.importedCharacter("Ada")
      openCharacter(library, "Ada")
      type(subject(), "she")
      tapOnPage(hasContentDescription(getString(Res.string.more)))
      tap(hasText(getString(Res.string.delete)) and hasClickAction())
      waitFor(hasText(getString(Res.string.delete_title, "Ada")))
      onAllNodes(hasText(getString(Res.string.delete)) and hasClickAction()).onLast().performClick()

      waitFor(hasText(getString(Res.string.snack_deleted, "Ada")))
      waitForNo(saveButton())
      onAllNodes(hasText(getString(Res.string.discard))).assertCountEquals(0)
    }
  }

  @Test
  fun aNewPageWhoseLorebooksCouldNotLoadSaysSoAndIsRetriedIntoTheEmptyPage() = runComposeUiTest {
    LiveLibrary.use { library ->
      showApp(library)
      waitFor(hasText(getString(Res.string.library_empty)))
      library.makeUnreadable("lorebooks")
      tap(hasText(getString(Res.string.add)) and hasClickAction())
      tap(hasText(getString(Res.string.create_write)) and hasClickAction())

      waitFor(hasText(getString(Res.string.lorebooks_not_loaded), substring = true))
      library.makeReadableAgain("lorebooks")
      tap(hasText(getString(Res.string.retry)) and hasClickAction())

      waitFor(hasText(getString(Res.string.new_character)))
      onAllNodes(hasText(getString(Res.string.lorebooks_not_loaded), substring = true)).assertCountEquals(0)
    }
  }

  @Test
  fun writeOneOpensAnEmptyPageAndSavingAddsTheCharacterToTheGrid() = runComposeUiTest {
    LiveLibrary.use { library ->
      showApp(library)
      waitFor(hasText(getString(Res.string.library_empty)))
      tap(hasText(getString(Res.string.add)) and hasClickAction())
      tap(hasText(getString(Res.string.create_write)) and hasClickAction())

      waitFor(hasText(getString(Res.string.new_character)))
      type(isFocused() and hasSetTextAction(), "Cy")
      tapPinned(saveButton() and isEnabled())

      waitFor(hasText(getString(Res.string.snack_saved, "Cy")))
      waitFor(tile("Cy"))
      waitFor(hasText(getString(Res.string.start_chat)) and hasClickAction())
      waitFor(saveButton() and isNotEnabled())
    }
  }

  @Test
  fun startAChatWorksFromThePinnedRowOnAScrolledCharacterPage() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.importedCharacter("Ada")
      openCharacter(library, "Ada")
      val startChatMatcher = hasText(getString(Res.string.start_chat)) and hasClickAction()
      val restTop = onNode(startChatMatcher).getBoundsInRoot().top
      onNode(hasText(getString(Res.string.field_creator_notes), substring = true)).performScrollTo()
      waitForIdle()

      val save = onNode(saveButton()).assertIsDisplayed().getBoundsInRoot()
      val startChat = onNode(startChatMatcher).assertIsDisplayed().getBoundsInRoot()
      val separator = onNodeWithTag(PINNED_HEADER_SEPARATOR_TAG).assertIsDisplayed().getBoundsInRoot()
      assertEquals(save.top, startChat.top)
      assertTrue(startChat.top < restTop, "pinned row must rise from rest ($restTop), got ${startChat.top}")
      assertTrue(
        startChat.top >= 0.dp && startChat.bottom <= separator.top,
        "row ($startChat) must sit above $separator",
      )

      tapPinned(startChatMatcher)

      waitFor(hasText(getString(Res.string.start_chat_title, "Ada")))
      waitFor(hasText(getString(Res.string.start_chat_start)) and hasClickAction())
    }
  }
}
