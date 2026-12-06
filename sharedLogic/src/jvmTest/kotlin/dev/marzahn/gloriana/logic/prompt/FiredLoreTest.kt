package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.lorebook.LorebookEntry
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.activation.FiredEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

private fun fired(content: String, order: Int): FiredEntry {
  val entry = LorebookEntry(Uuid.random(), LorebookEntryFields(content = content, order = order))
  return FiredEntry(entry, "Book", emptyList(), content, ejsErrors = emptyList(), placesSummary = false)
}

class FiredLoreTest {
  @Test
  fun entriesGoLowestOrderFirstAndOfEqualOrderTheOneThatFiredLaterGoesFirst() {
    val firedInOrder = listOf(fired("High", 20), fired("Tie first", 10), fired("Tie second", 10), fired("Low", 5))

    assertEquals(
      listOf("Low", "Tie second", "Tie first", "High"),
      firedInOrder.ascendingOrderLatestFiredFirst().map { it.content },
    )
  }
}
