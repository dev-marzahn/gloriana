package dev.marzahn.gloriana.logic.prompt.macros

import dev.marzahn.gloriana.logic.prompt.macros.Expansion.Expanded
import kotlin.random.Random

private const val MAX_REPEATED_NEWLINES = 100_000

private val NoArguments = 0..0
private val OptionalArgument = 0..1
private val OneArgument = 1..1
private val AnyArguments = 0..Int.MAX_VALUE
private val integerArgument = Regex("""^-?\d+$""")
private val unescapedComma = Regex("""(?<!\\),""")

internal class MacroCall(
  val arguments: List<String>,
  val context: MacroContext,
  val stableRandom: () -> Random,
)

internal class Macro(
  val name: String,
  val meaning: MacroMeaning,
  val aliases: List<String> = emptyList(),
  val arity: IntRange = NoArguments,
  val matchesCase: Boolean = false,
  private val exampleArguments: String = "",
  val expand: MacroCall.() -> Expansion,
) {
  init {
    require(needsArguments == exampleArguments.isNotEmpty()) {
      "{{$name}} needs example arguments exactly when it takes them"
    }
  }

  private val needsArguments: Boolean get() = arity.first > 0 || arity.last > 1

  val names: List<String> get() = listOf(name) + aliases

  val written: String get() = "{{$name$exampleArguments}}"
}

private fun coreMacro(
  macro: CoreMacro,
  aliases: List<String> = emptyList(),
  arity: IntRange = NoArguments,
  expand: MacroCall.() -> Expansion,
) = Macro(macro.macroName, macro, aliases, arity, exampleArguments = macro.exampleArguments, expand = expand)

internal class MacroTable(val rows: List<Macro>) {
  private val byExactName = rows
    .filter(Macro::matchesCase)
    .flatMap { row -> row.names.map { it to row } }
    .toMap()

  private val byAnyCaseName = rows
    .filterNot(Macro::matchesCase)
    .flatMap { row -> row.names.map { it.lowercase() to row } }
    .toMap()

  operator fun get(name: String): Macro? = byExactName[name] ?: byAnyCaseName[name.lowercase()]
}

internal val v1Macros = MacroTable(coreMacros() + pronounMacros())

internal fun coreMacros(): List<Macro> =
  listOf(
    coreMacro(CoreMacro.CharacterName) { Expanded(context.character.name) },
    coreMacro(CoreMacro.PersonaName) { Expanded(context.persona.name) },
    coreMacro(CoreMacro.PersonaDescription) { Expanded(context.persona.description) },
    coreMacro(CoreMacro.Description, aliases = listOf("charDescription")) { Expanded(context.character.description) },
    coreMacro(CoreMacro.Personality, aliases = listOf("charPersonality")) { Expanded(context.character.personality) },
    coreMacro(CoreMacro.Scenario, aliases = listOf("charScenario")) { Expanded(context.character.scenario) },
    coreMacro(CoreMacro.Time, arity = OptionalArgument) {
      val offset = arguments.firstOrNull()?.let(::utcOffsetSeconds)
      Expanded((offset?.let(context.clock::faceAt) ?: context.clock.face()).shortTime())
    },
    coreMacro(CoreMacro.Date) { Expanded(context.clock.face().longDate()) },
    coreMacro(CoreMacro.Weekday) { Expanded(context.clock.face().weekdayName()) },
    coreMacro(CoreMacro.Random, arity = AnyArguments) { Expanded(listItems(arguments).pickedWith(context.random)) },
    coreMacro(CoreMacro.Pick, arity = AnyArguments) { Expanded(listItems(arguments).pickedWith(stableRandom())) },
    coreMacro(CoreMacro.Roll, arity = OneArgument) { rolled(arguments.single(), context.random) },
    coreMacro(CoreMacro.Newline, arity = OptionalArgument) { newlines(arguments.firstOrNull()) },
    coreMacro(CoreMacro.Trim, arity = OptionalArgument) { Expansion.Trim },
    coreMacro(CoreMacro.Noop) { Expanded("") },
    coreMacro(CoreMacro.Comment, aliases = listOf("comment"), arity = OneArgument) { Expanded("") },
  )

private fun listItems(arguments: List<String>): List<String> {
  val single = arguments.singleOrNull()
  return when {
    single == null -> arguments
    ARGUMENT_SEPARATOR in single -> single.split(ARGUMENT_SEPARATOR).map(String::trim)
    else -> single.split(unescapedComma).map { it.trim().replace("\\,", ",") }
  }
}

private fun List<String>.pickedWith(random: Random): String = if (isEmpty()) "" else this[random.nextInt(size)]

private fun newlines(count: String?): Expansion = when (count) {
  null -> Expanded("\n")
  else -> count.trim()
    .takeIf(integerArgument::matches)
    ?.toIntOrNull()
    ?.takeIf { it in 0..MAX_REPEATED_NEWLINES }
    ?.let { Expanded("\n".repeat(it)) }
    ?: Expansion.AsWritten
}
