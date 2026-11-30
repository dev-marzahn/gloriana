package dev.marzahn.gloriana.ui.characters

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.dp
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.CharacterWritePoint
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.prompt.macros.PronounOwner
import dev.marzahn.gloriana.ui.GlorianaApp
import dev.marzahn.gloriana.ui.navigation.Destination
import dev.marzahn.gloriana.ui.navigation.EscapeKey
import dev.marzahn.gloriana.ui.navigation.rememberShellNavigator
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.changes_not_saved
import dev.marzahn.gloriana.ui.resources.delete
import dev.marzahn.gloriana.ui.resources.delete_title
import dev.marzahn.gloriana.ui.resources.discard
import dev.marzahn.gloriana.ui.resources.more
import dev.marzahn.gloriana.ui.resources.pronouns_not_saved
import dev.marzahn.gloriana.ui.resources.pronouns_of
import dev.marzahn.gloriana.ui.resources.save_pronouns
import dev.marzahn.gloriana.ui.resources.snack_deleted
import dev.marzahn.gloriana.ui.resources.snack_pronouns_saved
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.assertEachFieldShowsItsFormAboveAndItsMacroAsCodeBelow
import dev.marzahn.gloriana.ui.testing.assertEmptyFormsShowTheirExampleUnheardAndReadEmpty
import dev.marzahn.gloriana.ui.testing.assertPairsAtPhoneWidth
import dev.marzahn.gloriana.ui.testing.assertStacksAtLargeFontScale
import dev.marzahn.gloriana.ui.testing.importedCharacter
import dev.marzahn.gloriana.ui.testing.pronounField
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.getString
import org.koin.compose.koinInject
import org.koin.compose.navigation3.koinEntryProvider
import org.koin.core.annotation.KoinExperimentalAPI
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.uuid.Uuid

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class, KoinExperimentalAPI::class)
class CharacterPronounFieldTest {
  private suspend fun ComposeUiTest.openCharacter(library: LiveLibrary, name: String) {
    setContent {
      library.Show {
        Box(Modifier.size(1400.dp, 900.dp)) {
          val navigator = rememberShellNavigator(Destination.Library)
          GlorianaApp(koinEntryProvider(), escapeKey = EscapeKey(), navigator = navigator, messages = koinInject())
        }
      }
    }
    tap(hasText(name) and hasClickAction())
    waitFor(savePronouns())
  }

  private fun ComposeUiTest.waitFor(matcher: SemanticsMatcher) {
    waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
  }

  private fun ComposeUiTest.tap(matcher: SemanticsMatcher) {
    waitFor(matcher)
    onAllNodes(matcher).onFirst().performClick()
  }

  private fun ComposeUiTest.type(field: SemanticsMatcher, text: String) {
    waitFor(field)
    onNode(field).performTextReplacement(text)
  }

  private fun subject() = pronounField(PronounOwner.Character, PronounForm.Subjective)

  private fun objectForm() = pronounField(PronounOwner.Character, PronounForm.Objective)

  private suspend fun savePronouns() = hasText(getString(Res.string.save_pronouns)) and hasClickAction()

  private suspend fun LiveLibrary.storedPronouns(id: Uuid): Pronouns {
    val stored = koin.get<CharacterRepository>().storedCharacter(id).first()
    return assertIs<StoredCharacter.Readable>(stored).character.pronouns
  }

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
  fun typedPronounsSaveTrimmedAndSaveTurnsOffAgain() = runComposeUiTest {
    LiveLibrary.use { library ->
      val ada = library.importedCharacter("Ada")
      openCharacter(library, "Ada")
      waitFor(savePronouns() and isNotEnabled())

      type(subject(), "   ")
      waitFor(savePronouns() and isNotEnabled())
      type(subject(), " she ")
      type(objectForm(), "her")
      tap(savePronouns() and isEnabled())

      waitFor(hasText(getString(Res.string.snack_pronouns_saved, "Ada")))
      waitFor(savePronouns() and isNotEnabled())
      assertEquals(Pronouns(subject = "she", objective = "her"), library.storedPronouns(ada))
    }
  }

  @Test
  fun aFailedSaveKeepsWhatWasTypedAndSaysSo() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.importedCharacter("Ada")
      openCharacter(library, "Ada")
      type(subject(), "she")
      library.failingWrite = CharacterWritePoint.PronounsRowWritten
      tap(savePronouns() and isEnabled())

      waitFor(hasText(getString(Res.string.pronouns_not_saved, "Ada"), substring = true))
      waitFor(hasText("she"))
    }
  }

  @Test
  fun leavingWithUnsavedPronounsAsksAndDiscardDropsThem() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.importedCharacter("Ada")
      library.importedCharacter("Bo")
      openCharacter(library, "Ada")
      type(subject(), "she")
      tap(hasText("Bo") and hasClickAction())

      val pronounsOfAda = getString(Res.string.pronouns_of, "Ada")
      waitFor(hasText(getString(Res.string.changes_not_saved, pronounsOfAda)))
      tap(hasText(getString(Res.string.discard)) and hasClickAction())
      tap(hasText("Ada") and hasClickAction())
      waitFor(savePronouns() and isNotEnabled())
      onAllNodes(hasText("she")).assertCountEquals(0)
    }
  }

  @Test
  fun aDraftFollowsItsStoredRowWhenTheRowChangesElsewhere() = runComposeUiTest {
    LiveLibrary.use { library ->
      val ada = library.importedCharacter("Ada")
      openCharacter(library, "Ada")
      type(subject(), "she")
      waitFor(savePronouns() and isEnabled())

      library.koin.get<CharacterRepository>().savePronouns(ada, Pronouns(subject = "she"))

      waitFor(savePronouns() and isNotEnabled())
      waitFor(hasText("she"))
    }
  }

  @Test
  fun deletingTheCharacterDropsUnsavedPronounsWithoutAsking()= runComposeUiTest {
    LiveLibrary.use { library ->
      library.importedCharacter("Ada")
      openCharacter(library, "Ada")
      type(subject(), "she")
      tap(hasContentDescription(getString(Res.string.more)))
      tap(hasText(getString(Res.string.delete)) and hasClickAction())
      waitFor(hasText(getString(Res.string.delete_title, "Ada")))
      onAllNodes(hasText(getString(Res.string.delete)) and hasClickAction()).onLast().performClick()

      waitFor(hasText(getString(Res.string.snack_deleted, "Ada")))
      val save = savePronouns()
      waitUntil(timeoutMillis = WAIT_MILLIS) { onAllNodes(save).fetchSemanticsNodes().isEmpty() }
      onAllNodes(hasText(getString(Res.string.discard))).assertCountEquals(0)
    }
  }
}
