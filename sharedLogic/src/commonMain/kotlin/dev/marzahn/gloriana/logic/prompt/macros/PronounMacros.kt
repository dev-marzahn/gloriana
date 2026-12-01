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

enum class PronounOwner(
  private val prefix: String,
  internal val pronounsIn: (MacroContext) -> Pronouns,
  internal val aliases: (PronounForm) -> List<String>,
  internal val capitalisedAliases: (PronounForm) -> List<String>,
) {
  Persona(
    prefix = "",
    pronounsIn = { it.persona.pronouns },
    aliases = { listOf(it.sillyTavernName) },
    capitalisedAliases = { listOf("${it.sillyTavernName}Cap") },
  ),
  Character(
    prefix = CHARACTER_PREFIX,
    pronounsIn = MacroContext::characterPronouns,
    aliases = { emptyList() },
    capitalisedAliases = { listOf(CHARACTER_PREFIX + it.cardKeyAndMacroName.capitalised()) },
  ),
  ;

  fun macroName(form: PronounForm): String = prefix + form.cardKeyAndMacroName

  fun macro(form: PronounForm): String = "{{${macroName(form)}}}"

  internal fun capitalisedName(form: PronounForm): String = macroName(form).capitalised()
}

internal fun pronounMacros(): List<Macro> = PronounForm.entries.flatMap { form ->
  PronounOwner.entries.flatMap { owner ->
    listOf(
      pronounMacro(form, owner, owner.macroName(form), owner.aliases(form), capitalised = false),
      pronounMacro(form, owner, owner.capitalisedName(form), owner.capitalisedAliases(form), capitalised = true),
    )
  }
}

private fun pronounMacro(
  form: PronounForm,
  owner: PronounOwner,
  name: String,
  aliases: List<String>,
  capitalised: Boolean,
) = Macro(
  name,
  MacroMeaning.Pronoun(owner, form, capitalised),
  aliases,
  matchesCase = true,
  body = MacroBody.Inline {
    val value = form.valueIn(owner.pronounsIn(context)).orEmpty()
    Expanded(if (capitalised) value.capitalised() else value)
  },
)

private fun String.capitalised(): String = replaceFirstChar(Char::titlecaseChar)
