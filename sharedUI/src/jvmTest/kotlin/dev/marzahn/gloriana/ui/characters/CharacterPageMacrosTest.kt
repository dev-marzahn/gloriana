package dev.marzahn.gloriana.ui.characters

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.v2.runComposeUiTest
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.characters.fields.MACRO_ROW_TAG
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.field_creator_notes
import dev.marzahn.gloriana.ui.resources.field_description
import dev.marzahn.gloriana.ui.resources.field_main_prompt
import dev.marzahn.gloriana.ui.resources.field_post_history
import dev.marzahn.gloriana.ui.resources.long_field_macro_spoken
import dev.marzahn.gloriana.ui.resources.macro_original
import dev.marzahn.gloriana.ui.resources.macro_user
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import dev.marzahn.gloriana.ui.testing.importedCharacter
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
@HeavyUi
class CharacterPageMacrosTest {
  @Test
  fun mainPromptAndPostHistoryListTheOriginalPrompt() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.importedCharacter("Ada")
      openCharacter(library, "Ada")

      focusField(Res.string.field_main_prompt)
      waitFor(insertChip("original", Res.string.macro_original))

      focusField(Res.string.field_post_history)
      waitFor(insertChip("original", Res.string.macro_original))
    }
  }

  @Test
  fun anOrdinaryFieldListsTheStandardMacrosWithoutTheOriginalPrompt() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.importedCharacter("Ada")
      openCharacter(library, "Ada")

      focusField(Res.string.field_description)
      waitFor(insertChip("user", Res.string.macro_user))
      waitForNo(insertChip("original", Res.string.macro_original))
    }
  }

  @Test
  fun creatorNotesListNoMacros() = runComposeUiTest {
    LiveLibrary.use { library ->
      library.importedCharacter("Ada")
      openCharacter(library, "Ada")

      focusField(Res.string.field_creator_notes)
      waitForIdle()
      waitForNo(hasTestTag(MACRO_ROW_TAG))
    }
  }

  private suspend fun ComposeUiTest.focusField(label: StringResource) {
    tapOnPage(hasContentDescription(getString(label)) and hasSetTextAction())
    waitFor(hasContentDescription(getString(label)) and isFocused())
  }

  private suspend fun insertChip(name: String, meaning: StringResource) =
    hasContentDescription(getString(Res.string.long_field_macro_spoken, name, getString(meaning)))
}
