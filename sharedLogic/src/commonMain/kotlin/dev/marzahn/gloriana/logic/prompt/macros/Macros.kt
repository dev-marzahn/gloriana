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
  val aliases: List<String> = emptyList(),
  val arity: IntRange = NoArguments,
  val matchesCase: Boolean = false,
  val expand: MacroCall.() -> Expansion,
) {
  val names: List<String> get() = listOf(name) + aliases
}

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
    Macro("char") { Expanded(context.character.name) },
    Macro("user") { Expanded(context.persona.name) },
    Macro("persona") { Expanded(context.persona.description) },
    Macro("description", aliases = listOf("charDescription")) { Expanded(context.character.description) },
    Macro("personality", aliases = listOf("charPersonality")) { Expanded(context.character.personality) },
    Macro("scenario", aliases = listOf("charScenario")) { Expanded(context.character.scenario) },
    Macro("time", arity = OptionalArgument) {
      val offset = arguments.firstOrNull()?.let(::utcOffsetSeconds)
      Expanded((offset?.let(context.clock::faceAt) ?: context.clock.face()).shortTime())
    },
    Macro("date") { Expanded(context.clock.face().longDate()) },
    Macro("weekday") { Expanded(context.clock.face().weekdayName()) },
    Macro("random", arity = AnyArguments) { Expanded(listItems(arguments).pickedWith(context.random)) },
    Macro("pick", arity = AnyArguments) { Expanded(listItems(arguments).pickedWith(stableRandom())) },
    Macro("roll", arity = OneArgument) { rolled(arguments.single(), context.random) },
    Macro("newline", arity = OptionalArgument) { newlines(arguments.firstOrNull()) },
    Macro("trim", arity = OptionalArgument) { Expansion.Trim },
    Macro("noop") { Expanded("") },
    Macro("//", aliases = listOf("comment"), arity = OneArgument) { Expanded("") },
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
