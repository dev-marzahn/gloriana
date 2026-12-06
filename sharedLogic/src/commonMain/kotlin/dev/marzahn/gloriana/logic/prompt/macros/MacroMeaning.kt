package dev.marzahn.gloriana.logic.prompt.macros

import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.variables.VariableScope

sealed interface MacroMeaning {
  data class Pronoun(val owner: PronounOwner, val form: PronounForm, val capitalised: Boolean) : MacroMeaning

  data class Variable(val operation: VariableOperation, val scope: VariableScope) : MacroMeaning
}

enum class CoreMacro(
  internal val macroName: String,
  exampleArguments: String = "",
  internal val written: String = "{{$macroName$exampleArguments}}",
) : MacroMeaning {
  CharacterName("char"),
  PersonaName("user"),
  PersonaDescription("persona"),
  Description("description"),
  Personality("personality"),
  Scenario("scenario"),
  Summary("summary"),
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
  If("if", written = "{{if .flag}}…{{else}}…{{/if}}"),
  Else("else"),
}
