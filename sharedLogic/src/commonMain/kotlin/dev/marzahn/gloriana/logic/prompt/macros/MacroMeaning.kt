package dev.marzahn.gloriana.logic.prompt.macros

import dev.marzahn.gloriana.logic.characters.PronounForm

sealed interface MacroMeaning {
  data class Pronoun(val owner: PronounOwner, val form: PronounForm, val capitalised: Boolean) : MacroMeaning
}

enum class CoreMacro(internal val macroName: String, internal val exampleArguments: String = "") : MacroMeaning {
  CharacterName("char"),
  PersonaName("user"),
  PersonaDescription("persona"),
  Description("description"),
  Personality("personality"),
  Scenario("scenario"),
  Time("time"),
  Date("date"),
  Weekday("weekday"),
  Random("random", "::a::b::c"),
  Pick("pick", "::a::b::c"),
  Roll("roll", ":1d6"),
  Newline("newline"),
  Trim("trim"),
  Noop("noop"),
  Comment("//", " …"),
}
