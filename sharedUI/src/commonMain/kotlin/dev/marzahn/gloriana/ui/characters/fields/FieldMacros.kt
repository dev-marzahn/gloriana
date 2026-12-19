package dev.marzahn.gloriana.ui.characters.fields

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.prompt.macros.CoreMacro
import dev.marzahn.gloriana.logic.prompt.macros.MacroExample
import dev.marzahn.gloriana.logic.prompt.macros.MacroMeaning
import dev.marzahn.gloriana.logic.prompt.macros.OriginalPrompt
import dev.marzahn.gloriana.logic.prompt.macros.PronounCase
import dev.marzahn.gloriana.logic.prompt.macros.PronounOwner
import dev.marzahn.gloriana.logic.prompt.macros.VariableOperation
import dev.marzahn.gloriana.logic.prompt.macros.example
import dev.marzahn.gloriana.logic.variables.VariableScope
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.long_field_macro_comment_spoken
import dev.marzahn.gloriana.ui.resources.macro_addglobalvar
import dev.marzahn.gloriana.ui.resources.macro_addvar
import dev.marzahn.gloriana.ui.resources.macro_char
import dev.marzahn.gloriana.ui.resources.macro_char_obj
import dev.marzahn.gloriana.ui.resources.macro_char_obj_cap
import dev.marzahn.gloriana.ui.resources.macro_char_poss
import dev.marzahn.gloriana.ui.resources.macro_char_poss_cap
import dev.marzahn.gloriana.ui.resources.macro_char_poss_p
import dev.marzahn.gloriana.ui.resources.macro_char_poss_p_cap
import dev.marzahn.gloriana.ui.resources.macro_char_ref
import dev.marzahn.gloriana.ui.resources.macro_char_ref_cap
import dev.marzahn.gloriana.ui.resources.macro_char_sub
import dev.marzahn.gloriana.ui.resources.macro_char_sub_cap
import dev.marzahn.gloriana.ui.resources.macro_comment
import dev.marzahn.gloriana.ui.resources.macro_date
import dev.marzahn.gloriana.ui.resources.macro_decglobalvar
import dev.marzahn.gloriana.ui.resources.macro_decvar
import dev.marzahn.gloriana.ui.resources.macro_description
import dev.marzahn.gloriana.ui.resources.macro_getglobalvar
import dev.marzahn.gloriana.ui.resources.macro_getvar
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
import dev.marzahn.gloriana.ui.resources.macro_if
import dev.marzahn.gloriana.ui.resources.macro_incglobalvar
import dev.marzahn.gloriana.ui.resources.macro_incvar
import dev.marzahn.gloriana.ui.resources.macro_newline
import dev.marzahn.gloriana.ui.resources.macro_noop
import dev.marzahn.gloriana.ui.resources.macro_obj
import dev.marzahn.gloriana.ui.resources.macro_obj_cap
import dev.marzahn.gloriana.ui.resources.macro_original
import dev.marzahn.gloriana.ui.resources.macro_persona
import dev.marzahn.gloriana.ui.resources.macro_personality
import dev.marzahn.gloriana.ui.resources.macro_pick
import dev.marzahn.gloriana.ui.resources.macro_poss
import dev.marzahn.gloriana.ui.resources.macro_poss_cap
import dev.marzahn.gloriana.ui.resources.macro_poss_p
import dev.marzahn.gloriana.ui.resources.macro_poss_p_cap
import dev.marzahn.gloriana.ui.resources.macro_random
import dev.marzahn.gloriana.ui.resources.macro_ref
import dev.marzahn.gloriana.ui.resources.macro_ref_cap
import dev.marzahn.gloriana.ui.resources.macro_roll
import dev.marzahn.gloriana.ui.resources.macro_scenario
import dev.marzahn.gloriana.ui.resources.macro_setglobalvar
import dev.marzahn.gloriana.ui.resources.macro_setvar
import dev.marzahn.gloriana.ui.resources.macro_sub
import dev.marzahn.gloriana.ui.resources.macro_sub_cap
import dev.marzahn.gloriana.ui.resources.macro_summary
import dev.marzahn.gloriana.ui.resources.macro_time
import dev.marzahn.gloriana.ui.resources.macro_trim
import dev.marzahn.gloriana.ui.resources.macro_user
import dev.marzahn.gloriana.ui.resources.macro_weekday
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

enum class FieldMacros { None, Standard, WithOriginal }

internal class FieldMacro(
  val example: MacroExample,
  val meaning: StringResource,
  private val spoken: StringResource? = null,
) {
  val written: String get() = example.written

  @Composable
  fun spokenName(): String = spoken?.let { stringResource(it) } ?: example.name.replace('_', ' ')
}

internal class MacroGroup(val heading: StringResource, val macros: List<FieldMacro>)

internal val FieldMacros.groups: List<MacroGroup>
  get() = when (this) {
    FieldMacros.None -> emptyList()
    FieldMacros.Standard -> EngineGroups
    FieldMacros.WithOriginal -> listOf(PresetGroup) + EngineGroups
  }

internal val FieldMacros.macros: List<FieldMacro> get() = groups.flatMap(MacroGroup::macros)

internal fun TextFieldValue.inserting(macro: FieldMacro): TextFieldValue {
  val start = selection.min
  val inserted = text.replaceRange(start, selection.max, macro.written)
  val selected = macro.example.firstArgument?.let { TextRange(start + it.start, start + it.endExclusive) }
    ?: TextRange(start + macro.written.length)
  return TextFieldValue(inserted, selected)
}

private enum class EngineHeading(val text: StringResource) {
  Names(Res.string.macro_group_names),
  Character(Res.string.macro_group_character),
  Pronouns(Res.string.macro_group_pronouns),
  Summary(Res.string.macro_group_summary),
  Time(Res.string.macro_group_time),
  Random(Res.string.macro_group_random),
  Text(Res.string.macro_group_text),
  Conditions(Res.string.macro_group_conditions),
  Variables(Res.string.macro_group_variables),
}

private class Listed(val heading: EngineHeading, val macro: FieldMacro)

private val PresetGroup =
  MacroGroup(Res.string.macro_group_preset, listOf(FieldMacro(OriginalPrompt, Res.string.macro_original)))

private val EngineGroups: List<MacroGroup> = run {
  val listed = CoreMacro.entries.mapNotNull { it.listed } + pronounsListed() + variablesListed()
  val byHeading = listed.groupBy(Listed::heading)
  EngineHeading.entries.mapNotNull { heading ->
    byHeading[heading]?.let { rows -> MacroGroup(heading.text, rows.map(Listed::macro)) }
  }
}

private val CoreMacro.listed: Listed?
  get() = when (this) {
    CoreMacro.CharacterName -> under(EngineHeading.Names, Res.string.macro_char)
    CoreMacro.PersonaName -> under(EngineHeading.Names, Res.string.macro_user)
    CoreMacro.PersonaDescription -> under(EngineHeading.Names, Res.string.macro_persona)
    CoreMacro.Description -> under(EngineHeading.Character, Res.string.macro_description)
    CoreMacro.Personality -> under(EngineHeading.Character, Res.string.macro_personality)
    CoreMacro.Scenario -> under(EngineHeading.Character, Res.string.macro_scenario)
    CoreMacro.Summary -> under(EngineHeading.Summary, Res.string.macro_summary)
    CoreMacro.Time -> under(EngineHeading.Time, Res.string.macro_time)
    CoreMacro.Date -> under(EngineHeading.Time, Res.string.macro_date)
    CoreMacro.Weekday -> under(EngineHeading.Time, Res.string.macro_weekday)
    CoreMacro.Random -> under(EngineHeading.Random, Res.string.macro_random)
    CoreMacro.Pick -> under(EngineHeading.Random, Res.string.macro_pick)
    CoreMacro.Roll -> under(EngineHeading.Random, Res.string.macro_roll)
    CoreMacro.Newline -> under(EngineHeading.Text, Res.string.macro_newline)
    CoreMacro.Trim -> under(EngineHeading.Text, Res.string.macro_trim)
    CoreMacro.Noop -> under(EngineHeading.Text, Res.string.macro_noop)
    CoreMacro.Comment -> Listed(
      EngineHeading.Text,
      FieldMacro(example, Res.string.macro_comment, Res.string.long_field_macro_comment_spoken),
    )
    CoreMacro.If -> under(EngineHeading.Conditions, Res.string.macro_if)
    CoreMacro.Else -> null
  }

private fun CoreMacro.under(heading: EngineHeading, meaning: StringResource) =
  Listed(heading, FieldMacro(example, meaning))

private fun pronounsListed(): List<Listed> = PronounOwner.entries.flatMap { owner ->
  PronounForm.entries.flatMap { form ->
    PronounCase.entries.map { case ->
      val meaning = MacroMeaning.Pronoun(owner, form, case)
      Listed(EngineHeading.Pronouns, FieldMacro(meaning.example, meaning.wording))
    }
  }
}

private fun variablesListed(): List<Listed> = VariableScope.entries.flatMap { scope ->
  VariableOperation.entries.map { operation ->
    val meaning = MacroMeaning.Variable(operation, scope)
    Listed(EngineHeading.Variables, FieldMacro(meaning.example, meaning.wording))
  }
}

private val MacroMeaning.Pronoun.wording: StringResource
  get() = when (owner) {
    PronounOwner.Persona -> personaPronoun(form, case)
    PronounOwner.Character -> characterPronoun(form, case)
  }

private fun personaPronoun(form: PronounForm, case: PronounCase): StringResource = when (form) {
  PronounForm.Subjective -> case.pick(Res.string.macro_sub, Res.string.macro_sub_cap)
  PronounForm.Objective -> case.pick(Res.string.macro_obj, Res.string.macro_obj_cap)
  PronounForm.Possessive -> case.pick(Res.string.macro_poss, Res.string.macro_poss_cap)
  PronounForm.PossessivePronoun -> case.pick(Res.string.macro_poss_p, Res.string.macro_poss_p_cap)
  PronounForm.Reflexive -> case.pick(Res.string.macro_ref, Res.string.macro_ref_cap)
}

private fun characterPronoun(form: PronounForm, case: PronounCase): StringResource = when (form) {
  PronounForm.Subjective -> case.pick(Res.string.macro_char_sub, Res.string.macro_char_sub_cap)
  PronounForm.Objective -> case.pick(Res.string.macro_char_obj, Res.string.macro_char_obj_cap)
  PronounForm.Possessive -> case.pick(Res.string.macro_char_poss, Res.string.macro_char_poss_cap)
  PronounForm.PossessivePronoun -> case.pick(Res.string.macro_char_poss_p, Res.string.macro_char_poss_p_cap)
  PronounForm.Reflexive -> case.pick(Res.string.macro_char_ref, Res.string.macro_char_ref_cap)
}

private fun PronounCase.pick(asWritten: StringResource, capitalised: StringResource): StringResource =
  when (this) {
    PronounCase.AsWritten -> asWritten
    PronounCase.Capitalised -> capitalised
  }

private val MacroMeaning.Variable.wording: StringResource
  get() = when (scope) {
    VariableScope.Chat -> chatVariable(operation)
    VariableScope.Global -> globalVariable(operation)
  }

private fun chatVariable(operation: VariableOperation): StringResource = when (operation) {
  VariableOperation.Set -> Res.string.macro_setvar
  VariableOperation.Get -> Res.string.macro_getvar
  VariableOperation.Add -> Res.string.macro_addvar
  VariableOperation.Increment -> Res.string.macro_incvar
  VariableOperation.Decrement -> Res.string.macro_decvar
}

private fun globalVariable(operation: VariableOperation): StringResource = when (operation) {
  VariableOperation.Set -> Res.string.macro_setglobalvar
  VariableOperation.Get -> Res.string.macro_getglobalvar
  VariableOperation.Add -> Res.string.macro_addglobalvar
  VariableOperation.Increment -> Res.string.macro_incglobalvar
  VariableOperation.Decrement -> Res.string.macro_decglobalvar
}
