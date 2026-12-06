package dev.marzahn.gloriana.logic.prompt.macros

import dev.marzahn.gloriana.logic.prompt.macros.Expansion.Expanded
import kotlin.random.Random

private const val MAX_REPEATED_NEWLINES = 100_000

private val NoArguments = 0..0
private val OptionalArgument = 0..1
private val OneArgument = 1..1
private val AnyArguments = 0..Int.MAX_VALUE
private val ConditionAndContent = 2..2
private val integerArgument = Regex("""^-?\d+$""")
private val unescapedComma = Regex("""(?<!\\),""")

internal class MacroCall(
  val arguments: List<String>,
  val context: MacroContext,
  val stableRandom: () -> Random,
)

internal class BlockCall(
  val arguments: List<String>,
  val keepsWhitespace: Boolean,
  val context: MacroContext,
  val macros: MacroTable,
  val resolve: (String) -> String,
)

internal sealed interface MacroBody {
  fun accepts(call: MacroPiece.Call): Boolean

  class Inline(val expand: MacroCall.() -> Expansion) : MacroBody {
    override fun accepts(call: MacroPiece.Call): Boolean = !call.closes && !call.keepsWhitespace
  }

  class Block(val expand: BlockCall.() -> Expansion) : MacroBody {
    override fun accepts(call: MacroPiece.Call): Boolean = !call.closes

    fun opensWith(call: MacroPiece.Call, arity: IntRange): Boolean =
      accepts(call) && call.arguments.size + 1 in arity
  }
}

internal class Macro(
  val name: String,
  val meaning: MacroMeaning,
  val aliases: List<String> = emptyList(),
  val arity: IntRange = NoArguments,
  val matchesCase: Boolean = false,
  val written: String = "{{$name}}",
  val body: MacroBody,
) {
  init {
    require(needsArguments == (written != "{{$name}}")) {
      "{{$name}} is written with example arguments exactly when it takes them"
    }
  }

  private val needsArguments: Boolean get() = arity.first > 0 || arity.last > 1

  val names: List<String> get() = listOf(name) + aliases

  fun accepts(call: MacroPiece.Call): Boolean = body.accepts(call)

  fun opensBlockWith(call: MacroPiece.Call): Boolean = (body as? MacroBody.Block)?.opensWith(call, arity) == true
}

private fun coreMacro(
  macro: CoreMacro,
  aliases: List<String> = emptyList(),
  arity: IntRange = NoArguments,
  expand: MacroCall.() -> Expansion,
) = Macro(macro.macroName, macro, aliases, arity, written = macro.written, body = MacroBody.Inline(expand))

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

  fun opensBlock(call: MacroPiece.Call): Boolean = get(call.name)?.opensBlockWith(call) == true
}

internal val v1Macros = MacroTable(coreMacros() + variableMacros() + pronounMacros())

internal fun coreMacros(): List<Macro> =
  listOf(
    coreMacro(CoreMacro.CharacterName) { Expanded(context.character.name) },
    coreMacro(CoreMacro.PersonaName) { Expanded(context.persona.name) },
    coreMacro(CoreMacro.PersonaDescription) {
      context.filledOr(CoreMacro.PersonaDescription, context.persona.description)
    },
    coreMacro(CoreMacro.Description, aliases = listOf("charDescription")) { Expanded(context.character.description) },
    coreMacro(CoreMacro.Personality, aliases = listOf("charPersonality")) {
      context.filledOr(CoreMacro.Personality, context.character.personality)
    },
    coreMacro(CoreMacro.Scenario, aliases = listOf("charScenario")) {
      context.filledOr(CoreMacro.Scenario, context.character.scenario)
    },
    coreMacro(CoreMacro.Summary, aliases = listOf("sum")) { Expansion.Summary(context.summary) },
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
    Macro(
      CoreMacro.If.macroName,
      CoreMacro.If,
      arity = ConditionAndContent,
      written = CoreMacro.If.written,
      body = MacroBody.Block { conditional() },
    ),
    coreMacro(CoreMacro.Else) { Expanded("") },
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
