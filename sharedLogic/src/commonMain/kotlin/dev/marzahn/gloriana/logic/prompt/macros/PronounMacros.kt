package dev.marzahn.gloriana.logic.prompt.macros

import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.prompt.macros.Expansion.Expanded

private const val CHARACTER_PREFIX = "char_"

private val PronounForm.sillyTavernName: String
  get() = when (this) {
    PronounForm.Subjective -> "pronounSubjective"
    PronounForm.Objective -> "pronounObjective"
    PronounForm.Possessive -> "pronounPosDet"
    PronounForm.PossessivePronoun -> "pronounPosPro"
    PronounForm.Reflexive -> "pronounReflexive"
  }

enum class PronounCase(internal val appliedTo: (String) -> String) {
  AsWritten({ it }),
  Capitalised({ it.capitalised() }),
}

enum class PronounOwner(
  private val prefix: String,
  internal val pronounsIn: (MacroContext) -> Pronouns,
  private val asWrittenAliases: (PronounForm) -> List<String>,
  private val capitalisedAliases: (PronounForm) -> List<String>,
) {
  Persona(
    prefix = "",
    pronounsIn = { it.speakers.persona.pronouns },
    asWrittenAliases = { listOf(it.sillyTavernName) },
    capitalisedAliases = { listOf("${it.sillyTavernName}Cap") },
  ),
  Character(
    prefix = CHARACTER_PREFIX,
    pronounsIn = { it.speakers.characterPronouns },
    asWrittenAliases = { emptyList() },
    capitalisedAliases = { listOf((CHARACTER_PREFIX + it.cardKeyAndMacroName).capitalised()) },
  ),
  ;

  fun macroName(form: PronounForm): String = macroName(form, PronounCase.AsWritten)

  fun macro(form: PronounForm): String = "{{${macroName(form)}}}"

  internal fun macroName(form: PronounForm, case: PronounCase): String = when (case) {
    PronounCase.AsWritten -> prefix + form.cardKeyAndMacroName
    PronounCase.Capitalised -> prefix + form.cardKeyAndMacroName.capitalised()
  }

  internal fun aliases(form: PronounForm, case: PronounCase): List<String> = when (case) {
    PronounCase.AsWritten -> asWrittenAliases(form)
    PronounCase.Capitalised -> capitalisedAliases(form)
  }
}

internal fun pronounMacros(): List<Macro> = PronounForm.entries.flatMap { form ->
  PronounOwner.entries.flatMap { owner ->
    PronounCase.entries.map { case -> pronounMacro(MacroMeaning.Pronoun(owner, form, case)) }
  }
}

private fun pronounMacro(meaning: MacroMeaning.Pronoun): Macro {
  val (owner, form, case) = meaning
  return Macro(
    MacroExample.bare(owner.macroName(form, case)),
    meaning,
    owner.aliases(form, case),
    matchesCase = true,
    body = MacroBody.Inline {
      Expanded(case.appliedTo(form.valueIn(owner.pronounsIn(context)).orEmpty()))
    },
  )
}

private fun String.capitalised(): String = replaceFirstChar(Char::titlecaseChar)
