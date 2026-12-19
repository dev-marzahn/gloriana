package dev.marzahn.gloriana.ui.characters

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue

internal enum class GreetingsTab(val list: GreetingList?) {
  First(null),
  Alternate(GreetingList.Alternate),
  Group(GreetingList.Group),
}

internal class ShownGreetings(tab: GreetingsTab = GreetingsTab.First, picked: Map<GreetingList, Int?> = emptyMap()) {
  var tab by mutableStateOf(tab)
    private set
  var aimed by mutableStateOf<Aimed?>(null)
  private var picked by mutableStateOf(picked)
  private var arriving by mutableStateOf(emptyMap<GreetingList, Int>())
  private var seen: CharacterCopy? = null

  fun select(tab: GreetingsTab) {
    this.tab = tab
    aimed = null
  }

  fun show(list: GreetingList, key: Int?) {
    picked = picked + (list to key)
    arriving = arriving - list
  }

  fun showOnceAdded(list: GreetingList, key: Int) {
    arriving = arriving + (list to key)
  }

  fun shownIn(copy: CharacterCopy, list: GreetingList): Int? =
    arriving[list]?.takeIf { copy.holds(list, it) } ?: followed(seen, copy, list, picked[list])

  fun settle(copy: CharacterCopy) {
    picked = GreetingList.entries.associateWith { shownIn(copy, it) }
    val renumbered = seen?.let(copy::renumbers) == true
    arriving = if (renumbered) emptyMap() else arriving.filter { (list, key) -> !copy.holds(list, key) }
    seen = copy
  }

  companion object {
    val Saver = listSaver<ShownGreetings, Int?>(
      save = { shown -> listOf(shown.tab.ordinal) + GreetingList.entries.map { shown.picked[it] } },
      restore = { saved ->
        ShownGreetings(
          GreetingsTab.entries[requireNotNull(saved.first())],
          GreetingList.entries.zip(saved.drop(1)).toMap(),
        )
      },
    )
  }
}

private fun CharacterCopy.renumbers(before: CharacterCopy): Boolean =
  basis !== before.basis || rekeysSavedFormOf(before)

private fun CharacterCopy.rekeysSavedFormOf(before: CharacterCopy): Boolean =
  GreetingList.entries.all { greetings(it).map(Greeting::text) == before.kept(it).map(Greeting::text) } &&
    GreetingList.entries.any { keysIn(it) != before.kept(it).map(Greeting::key).toSet() }

private fun CharacterCopy.keysIn(list: GreetingList): Set<Int> = greetings(list).map(Greeting::key).toSet()

private fun CharacterCopy.holds(list: GreetingList, key: Int): Boolean = greetings(list).any { it.key == key }

internal fun followed(before: CharacterCopy?, after: CharacterCopy, list: GreetingList, shown: Int?): Int? {
  val now = after.greetings(list).map(Greeting::key)
  val order = before?.greetings(list)?.map(Greeting::key).orEmpty()
  return when {
    before == null || shown == null || shown !in order -> shown?.takeIf { it in now } ?: now.firstOrNull()
    after.renumbers(before) -> renumbered(before, now, list, order, shown)
    else -> nearestSurvivor(order, shown) { it in now }
  }
}

private fun renumbered(before: CharacterCopy, now: List<Int>, list: GreetingList, order: List<Int>, shown: Int): Int? {
  val survivors = before.kept(list).map(Greeting::key)
  if (survivors.size != now.size) return now.getOrNull(order.indexOf(shown).coerceAtMost(now.lastIndex))
  return nearestSurvivor(order, shown) { it in survivors }?.let { now[survivors.indexOf(it)] }
}

private fun nearestSurvivor(order: List<Int>, key: Int, survives: (Int) -> Boolean): Int? {
  val at = order.indexOf(key)
  return order.take(at + 1).lastOrNull(survives) ?: order.drop(at + 1).firstOrNull(survives)
}
