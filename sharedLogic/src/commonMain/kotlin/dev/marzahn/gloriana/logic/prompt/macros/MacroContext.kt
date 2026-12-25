package dev.marzahn.gloriana.logic.prompt.macros

import dev.marzahn.gloriana.logic.variables.VariableSession
import kotlin.random.Random
import kotlin.uuid.Uuid

class ClockReading(val epochMillis: Long, val utcOffsetSeconds: Int)

class MacroMoment(val clock: ClockReading, val seed: Long)

fun interface MacroMoments {
  fun now(): MacroMoment
}

class MacroOccasion internal constructor(moment: MacroMoment, chatId: Uuid) {
  val clock: ClockReading = moment.clock
  val random: Random = Random(moment.seed)
  private val pickSeed = chatId.toLongs { mostSignificant, leastSignificant -> mostSignificant xor leastSignificant }

  internal fun pickRandom(text: String, site: String): Random =
    Random("$pickSeed-${text.hashCode()}-$site".hashCode())
}

class MacroContext private constructor(
  val speakers: MacroSpeakers,
  val occasion: MacroOccasion,
  val variables: VariableSession,
  val summary: String,
  private val filled: Map<CoreMacro, String> = emptyMap(),
) {
  fun filling(macro: CoreMacro, value: String): MacroContext =
    MacroContext(speakers, occasion, variables, summary, filled + (macro to value))

  internal fun filledOr(macro: CoreMacro, unfilled: String): Expansion =
    filled[macro]?.let(Expansion::Verbatim) ?: Expansion.Expanded(unfilled)

  companion object {
    fun inChat(
      speakers: MacroSpeakers,
      moment: MacroMoment,
      chatId: Uuid,
      variables: VariableSession,
      summary: String = "",
    ): MacroContext = MacroContext(speakers, MacroOccasion(moment, chatId), variables, summary)
  }
}
