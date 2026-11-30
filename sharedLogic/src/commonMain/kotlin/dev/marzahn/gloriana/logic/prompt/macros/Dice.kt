package dev.marzahn.gloriana.logic.prompt.macros

import dev.marzahn.gloriana.logic.prompt.macros.Expansion.Expanded
import kotlin.random.Random

private const val MAX_DICE = 1_000L
private const val MAX_SIDES = 1_000_000_000L
private const val MAX_MODIFIER = 1_000_000_000L

private val sidesOnly = Regex("""^\d+$""")
private val diceFormula = Regex("""^([1-9]\d*)?d([1-9]\d*)([+-]\d+)?$""", RegexOption.IGNORE_CASE)

private class Dice(val count: Long, val sides: Long, val modifier: Long)

internal fun rolled(formula: String, random: Random): Expansion {
  val written = if (sidesOnly.matches(formula)) "1d$formula" else formula
  val match = diceFormula.find(written) ?: return Expanded("")
  val (count, sides, modifier) = match.destructured
  return dice(count, sides, modifier)?.let { Expanded(it.total(random).toString()) } ?: Expansion.AsWritten
}

private fun dice(count: String, sides: String, modifier: String): Dice? {
  val diceCount = count.ifEmpty { "1" }.toLongOrNull()?.takeIf { it <= MAX_DICE }
  val sideCount = sides.toLongOrNull()?.takeIf { it <= MAX_SIDES }
  val bonus = modifier.ifEmpty { "0" }.toLongOrNull()?.takeIf { it in -MAX_MODIFIER..MAX_MODIFIER }
  return if (diceCount == null || sideCount == null || bonus == null) null else Dice(diceCount, sideCount, bonus)
}

private fun Dice.total(random: Random): Long = (1..count).sumOf { random.nextLong(sides) + 1 } + modifier
