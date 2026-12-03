package dev.marzahn.gloriana.logic.lorebook.activation

import kotlin.random.Random

private val groupSeparator = Regex(",\\s*")

private fun Triggered.groupNames(): List<String> = fields.group.split(groupSeparator).filter(String::isNotEmpty)

internal class InclusionGroups(private val timed: TimedEffects, private val random: Random) {
  suspend fun winners(
    triggered: List<Triggered>,
    activatedGroups: Set<String>,
    score: suspend (Triggered) -> Int,
  ): List<Triggered> {
    val groups = LinkedHashMap<String, MutableList<Triggered>>()
    triggered.forEach { entry -> entry.groupNames().forEach { groups.getOrPut(it) { mutableListOf() } += entry } }
    if (groups.isEmpty()) return triggered
    val stuck = groups.filterValues { group -> group.any { timed.isSticky(it.id) } }.keys
    val losers = groups.flatMap { (name, group) -> timedOut(group, sticky = name in stuck) }.toMutableSet()
    val scored = groups.filterKeys { it !in stuck }.mapValues { (_, group) -> survivorsOfScoring(group, score) }
    scored.forEach { (name, survivors) ->
      losers += groups.getValue(name) - survivors.toSet()
      losers += if (name in activatedGroups) survivors else drawLosers(survivors)
    }
    return triggered.filterNot { it in losers }
  }

  private fun timedOut(group: List<Triggered>, sticky: Boolean): List<Triggered> =
    group.filter { (sticky && !timed.isSticky(it.id)) || timed.onCooldown(it.id) || timed.isDelayed(it.id) }

  private suspend fun survivorsOfScoring(group: List<Triggered>, score: suspend (Triggered) -> Int): List<Triggered> {
    if (group.none { it.fields.useGroupScoring == true }) return group
    val scores = group.associateWith { score(it) }
    val best = scores.values.max()
    return group.filterNot { it.fields.useGroupScoring == true && scores.getValue(it) < best }
  }

  private fun drawLosers(group: List<Triggered>): List<Triggered> =
    drawn(group)?.let { winner -> group.filter { it !== winner } }.orEmpty()

  private fun drawn(group: List<Triggered>): Triggered? =
    if (group.size <= 1) null else group.filter { it.fields.groupOverride }.maxByOrNull { it.order } ?: rolled(group)

  private fun rolled(group: List<Triggered>): Triggered? {
    val roll = random.nextDouble() * group.sumOf { it.fields.groupWeight }
    val reached = group.runningFold(0) { weight, entry -> weight + entry.fields.groupWeight }.drop(1)
    return group.zip(reached).firstOrNull { (_, weight) -> roll <= weight }?.first
  }
}
