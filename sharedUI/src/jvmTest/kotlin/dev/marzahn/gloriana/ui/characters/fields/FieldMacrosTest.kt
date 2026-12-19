package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import dev.marzahn.gloriana.logic.testing.HeavyUi
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.macro_group_character
import dev.marzahn.gloriana.ui.resources.macro_group_conditions
import dev.marzahn.gloriana.ui.resources.macro_group_names
import dev.marzahn.gloriana.ui.resources.macro_group_preset
import dev.marzahn.gloriana.ui.resources.macro_group_pronouns
import dev.marzahn.gloriana.ui.resources.macro_group_random
import dev.marzahn.gloriana.ui.resources.macro_group_summary
import dev.marzahn.gloriana.ui.resources.macro_group_text
import dev.marzahn.gloriana.ui.resources.macro_group_time
import dev.marzahn.gloriana.ui.resources.macro_group_variables
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private val pronounsInOrder = listOf(
  "{{sub}}", "{{Sub}}", "{{obj}}", "{{Obj}}", "{{poss}}", "{{Poss}}", "{{poss_p}}", "{{Poss_p}}", "{{ref}}", "{{Ref}}",
  "{{char_sub}}", "{{char_Sub}}", "{{char_obj}}", "{{char_Obj}}", "{{char_poss}}", "{{char_Poss}}",
  "{{char_poss_p}}", "{{char_Poss_p}}", "{{char_ref}}", "{{char_Ref}}",
)

private val variablesInOrder = listOf(
  "{{setvar::name::value}}", "{{getvar::name}}", "{{addvar::name::1}}", "{{incvar::name}}", "{{decvar::name}}",
  "{{setglobalvar::name::value}}", "{{getglobalvar::name}}", "{{addglobalvar::name::1}}",
  "{{incglobalvar::name}}", "{{decglobalvar::name}}",
)

private val standardInOrder = listOf("{{char}}", "{{user}}", "{{persona}}") +
  listOf("{{description}}", "{{personality}}", "{{scenario}}") +
  pronounsInOrder +
  listOf("{{summary}}", "{{time}}", "{{date}}", "{{weekday}}") +
  listOf("{{random::a::b::c}}", "{{pick::a::b::c}}", "{{roll:1d6}}") +
  listOf("{{newline}}", "{{trim}}", "{{noop}}", "{{// …}}") +
  listOf("{{if .flag}}…{{else}}…{{/if}}") +
  variablesInOrder

private val engineHeadings = listOf(
  Res.string.macro_group_names,
  Res.string.macro_group_character,
  Res.string.macro_group_pronouns,
  Res.string.macro_group_summary,
  Res.string.macro_group_time,
  Res.string.macro_group_random,
  Res.string.macro_group_text,
  Res.string.macro_group_conditions,
  Res.string.macro_group_variables,
)

private fun macro(written: String) = FieldMacros.WithOriginal.macros.first { it.written == written }

private fun FieldMacro.selectedExample() =
  example.firstArgument?.let { written.substring(it.start, it.endExclusive) }

@OptIn(ExperimentalTestApi::class)
class FieldMacrosTest {
  @Test
  fun aFieldWithoutMacrosListsNone() {
    assertEquals(emptyList(), FieldMacros.None.groups)
  }

  @Test
  fun theOrdinaryListRunsFromNamesToVariablesOneRowPerMacro() {
    assertEquals(engineHeadings, FieldMacros.Standard.groups.map { it.heading })
    assertEquals(standardInOrder, FieldMacros.Standard.macros.map { it.written })
  }

  @Test
  fun aPresetPromptListsTheOriginalFirstThenTheOrdinaryList() {
    val headings = FieldMacros.WithOriginal.groups.map { it.heading }
    assertEquals(listOf(Res.string.macro_group_preset) + engineHeadings, headings)
    assertEquals(listOf("{{original}}") + standardInOrder, FieldMacros.WithOriginal.macros.map { it.written })
  }

  @Test
  fun eachMacroSelectsItsFirstExampleArgument() {
    assertEquals(
      listOf("a", "a", "1d6", "…", ".flag", "name", "name"),
      listOf(
        "{{random::a::b::c}}",
        "{{pick::a::b::c}}",
        "{{roll:1d6}}",
        "{{// …}}",
        "{{if .flag}}…{{else}}…{{/if}}",
        "{{setvar::name::value}}",
        "{{decglobalvar::name}}",
      ).map { macro(it).selectedExample() },
    )
    assertNull(macro("{{char_Sub}}").example.firstArgument)
  }

  @HeavyUi
  @Test
  fun aMacroIsSpokenByItsNameWithUnderscoresAsSpacesAndTheCommentAsAWord() = runComposeUiTest {
    val spoken = mutableListOf<String>()
    setContent {
      listOf("{{char_Sub}}", "{{// …}}", "{{if .flag}}…{{else}}…{{/if}}", "{{roll:1d6}}").forEach {
        spoken += macro(it).spokenName()
      }
    }

    assertEquals(listOf("char Sub", "comment", "if", "roll"), spoken)
  }

  @HeavyUi
  @Test
  fun aCapitalisedPronounReadsAsItsFormCapitalised() = runComposeUiTest {
    var meaning = ""
    setContent { meaning = stringResource(macro("{{char_Sub}}").meaning) }

    assertEquals("The Character's subject pronoun, capitalised", meaning)
  }

  @Test
  fun insertingReplacesTheSelectionAndSelectsTheExample() {
    val inserted = TextFieldValue("Ask the dice.", TextRange(8, 12)).inserting(macro("{{roll:1d6}}"))

    assertEquals("Ask the {{roll:1d6}}.", inserted.text)
    assertEquals(TextRange(15, 18), inserted.selection)
  }

  @Test
  fun insertingAMacroWithoutAnExamplePutsTheCaretAfterIt() {
    val inserted = TextFieldValue("Hello, !", TextRange(7)).inserting(macro("{{user}}"))

    assertEquals("Hello, {{user}}!", inserted.text)
    assertEquals(TextRange(15), inserted.selection)
  }
}
