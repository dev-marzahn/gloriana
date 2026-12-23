package dev.marzahn.gloriana.logic.prompt.macros

import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.variables.VariableScope

sealed interface MacroMeaning {
  data class Pronoun(val owner: PronounOwner, val form: PronounForm, val case: PronounCase) : MacroMeaning

  data class Variable(val operation: VariableOperation, val scope: VariableScope) : MacroMeaning
}

class MacroExample private constructor(
  val name: String,
  val written: String,
  val firstArgument: OpenEndRange<Int>?,
) {
  internal companion object {
    fun bare(name: String) = MacroExample(name, "{{$name}}", firstArgument = null)

    fun called(
      name: String,
      separator: String,
      first: String,
      rest: List<String> = emptyList(),
      following: String = "",
    ): MacroExample {
      val opening = "{{$name$separator"
      val arguments = (listOf(first) + rest).joinToString(separator)
      return MacroExample(name, "$opening$arguments}}$following", opening.length..<opening.length + first.length)
    }
  }
}

val OriginalPrompt: MacroExample = MacroExample.bare("original")

private val otherChoices = listOf("b", "c")

enum class CoreMacro(val example: MacroExample) : MacroMeaning {
  CharacterName(MacroExample.bare("char")),
  PersonaName(MacroExample.bare("user")),
  PersonaDescription(MacroExample.bare("persona")),
  Description(MacroExample.bare("description")),
  Personality(MacroExample.bare("personality")),
  Scenario(MacroExample.bare("scenario")),
  Summary(MacroExample.bare("summary")),
  Time(MacroExample.bare("time")),
  Date(MacroExample.bare("date")),
  Weekday(MacroExample.bare("weekday")),
  Random(MacroExample.called("random", ARGUMENT_SEPARATOR, "a", otherChoices)),
  Pick(MacroExample.called("pick", ARGUMENT_SEPARATOR, "a", otherChoices)),
  Roll(MacroExample.called("roll", ":", "1d6")),
  Newline(MacroExample.bare("newline")),
  Trim(MacroExample.bare("trim")),
  Noop(MacroExample.bare("noop")),
  Comment(MacroExample.called("//", " ", "…")),
  If(MacroExample.called("if", " ", ".flag", following = "…{{else}}…{{/if}}")),
  Else(MacroExample.bare("else")),
  ;

  internal val macroName: String get() = example.name
}
