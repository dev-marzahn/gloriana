package dev.marzahn.gloriana.logic.prompt.macros

import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.personas.PersonaInPrompt
import dev.marzahn.gloriana.logic.variables.VariableSession
import kotlin.random.Random
import kotlin.uuid.Uuid

class ClockReading(val epochMillis: Long, val utcOffsetSeconds: Int)

class MacroMoment(val clock: ClockReading, val seed: Long)

fun interface MacroMoments {
  fun now(): MacroMoment
}

class MacroContext private constructor(
  val character: CharacterFields,
  val characterPronouns: Pronouns,
  val persona: PersonaInPrompt,
  val clock: ClockReading,
  val random: Random,
  val pickSeed: Long,
  val variables: VariableSession,
) {
  companion object {
    fun inChat(
      character: CharacterFields,
      characterPronouns: Pronouns,
      persona: PersonaInPrompt,
      moment: MacroMoment,
      chatId: Uuid,
      variables: VariableSession,
    ): MacroContext = MacroContext(
      character,
      characterPronouns,
      persona,
      moment.clock,
      Random(moment.seed),
      pickSeed = chatId.toLongs { mostSignificant, leastSignificant -> mostSignificant xor leastSignificant },
      variables,
    )
  }
}
