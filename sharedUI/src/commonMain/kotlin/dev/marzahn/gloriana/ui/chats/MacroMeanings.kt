package dev.marzahn.gloriana.ui.chats

import androidx.compose.runtime.Composable
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.prompt.macros.CoreMacro
import dev.marzahn.gloriana.logic.prompt.macros.MacroMeaning
import dev.marzahn.gloriana.logic.prompt.macros.PronounOwner
import dev.marzahn.gloriana.logic.prompt.macros.VariableOperation
import dev.marzahn.gloriana.logic.variables.VariableScope
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.macro_meaning_char
import dev.marzahn.gloriana.ui.resources.macro_meaning_comment
import dev.marzahn.gloriana.ui.resources.macro_meaning_date
import dev.marzahn.gloriana.ui.resources.macro_meaning_description
import dev.marzahn.gloriana.ui.resources.macro_meaning_else
import dev.marzahn.gloriana.ui.resources.macro_meaning_if
import dev.marzahn.gloriana.ui.resources.macro_meaning_variable_add
import dev.marzahn.gloriana.ui.resources.macro_meaning_variable_decrement
import dev.marzahn.gloriana.ui.resources.macro_meaning_variable_get
import dev.marzahn.gloriana.ui.resources.macro_meaning_variable_increment
import dev.marzahn.gloriana.ui.resources.macro_meaning_variable_set
import dev.marzahn.gloriana.ui.resources.macro_meaning_newline
import dev.marzahn.gloriana.ui.resources.macro_meaning_noop
import dev.marzahn.gloriana.ui.resources.macro_meaning_persona
import dev.marzahn.gloriana.ui.resources.macro_meaning_personality
import dev.marzahn.gloriana.ui.resources.macro_meaning_pick
import dev.marzahn.gloriana.ui.resources.macro_meaning_pronoun_capitalised
import dev.marzahn.gloriana.ui.resources.macro_meaning_pronoun_character
import dev.marzahn.gloriana.ui.resources.macro_meaning_pronoun_persona
import dev.marzahn.gloriana.ui.resources.macro_meaning_random
import dev.marzahn.gloriana.ui.resources.macro_meaning_roll
import dev.marzahn.gloriana.ui.resources.macro_meaning_scenario
import dev.marzahn.gloriana.ui.resources.macro_meaning_summary
import dev.marzahn.gloriana.ui.resources.macro_meaning_time
import dev.marzahn.gloriana.ui.resources.macro_meaning_trim
import dev.marzahn.gloriana.ui.resources.macro_meaning_user
import dev.marzahn.gloriana.ui.resources.macro_meaning_weekday
import dev.marzahn.gloriana.ui.resources.macro_pronoun_objective
import dev.marzahn.gloriana.ui.resources.macro_pronoun_possessive
import dev.marzahn.gloriana.ui.resources.macro_pronoun_possessive_pronoun
import dev.marzahn.gloriana.ui.resources.macro_pronoun_reflexive
import dev.marzahn.gloriana.ui.resources.macro_pronoun_subjective
import dev.marzahn.gloriana.ui.resources.macro_variable_chat
import dev.marzahn.gloriana.ui.resources.macro_variable_global
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val CoreMacro.meaning: StringResource
  get() = when (this) {
    CoreMacro.CharacterName -> Res.string.macro_meaning_char
    CoreMacro.PersonaName -> Res.string.macro_meaning_user
    CoreMacro.PersonaDescription -> Res.string.macro_meaning_persona
    CoreMacro.Description -> Res.string.macro_meaning_description
    CoreMacro.Personality -> Res.string.macro_meaning_personality
    CoreMacro.Scenario -> Res.string.macro_meaning_scenario
    CoreMacro.Summary -> Res.string.macro_meaning_summary
    CoreMacro.Time -> Res.string.macro_meaning_time
    CoreMacro.Date -> Res.string.macro_meaning_date
    CoreMacro.Weekday -> Res.string.macro_meaning_weekday
    CoreMacro.Random -> Res.string.macro_meaning_random
    CoreMacro.Pick -> Res.string.macro_meaning_pick
    CoreMacro.Roll -> Res.string.macro_meaning_roll
    CoreMacro.Newline -> Res.string.macro_meaning_newline
    CoreMacro.Trim -> Res.string.macro_meaning_trim
    CoreMacro.Noop -> Res.string.macro_meaning_noop
    CoreMacro.Comment -> Res.string.macro_meaning_comment
    CoreMacro.If -> Res.string.macro_meaning_if
    CoreMacro.Else -> Res.string.macro_meaning_else
  }

private val VariableOperation.meaning: StringResource
  get() = when (this) {
    VariableOperation.Set -> Res.string.macro_meaning_variable_set
    VariableOperation.Get -> Res.string.macro_meaning_variable_get
    VariableOperation.Add -> Res.string.macro_meaning_variable_add
    VariableOperation.Increment -> Res.string.macro_meaning_variable_increment
    VariableOperation.Decrement -> Res.string.macro_meaning_variable_decrement
  }

private val VariableScope.variable: StringResource
  get() = when (this) {
    VariableScope.Chat -> Res.string.macro_variable_chat
    VariableScope.Global -> Res.string.macro_variable_global
  }

private val PronounForm.spoken: StringResource
  get() = when (this) {
    PronounForm.Subjective -> Res.string.macro_pronoun_subjective
    PronounForm.Objective -> Res.string.macro_pronoun_objective
    PronounForm.Possessive -> Res.string.macro_pronoun_possessive
    PronounForm.PossessivePronoun -> Res.string.macro_pronoun_possessive_pronoun
    PronounForm.Reflexive -> Res.string.macro_pronoun_reflexive
  }

private val PronounOwner.whose: StringResource
  get() = when (this) {
    PronounOwner.Persona -> Res.string.macro_meaning_pronoun_persona
    PronounOwner.Character -> Res.string.macro_meaning_pronoun_character
  }

@Composable
internal fun meaningOf(meaning: MacroMeaning): String = when (meaning) {
  is CoreMacro -> stringResource(meaning.meaning)
  is MacroMeaning.Pronoun -> {
    val owned = stringResource(meaning.owner.whose, stringResource(meaning.form.spoken))
    if (meaning.capitalised) stringResource(Res.string.macro_meaning_pronoun_capitalised, owned) else owned
  }
  is MacroMeaning.Variable -> stringResource(meaning.operation.meaning, stringResource(meaning.scope.variable))
}
