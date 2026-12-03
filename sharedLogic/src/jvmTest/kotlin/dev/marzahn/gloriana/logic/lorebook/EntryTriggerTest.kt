package dev.marzahn.gloriana.logic.lorebook

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EntryTriggerTest {
  private val stored = LorebookEntryFields(triggers = listOf("swipe", "someday", "quiet"))

  @Test
  fun storedTriggersReadAsTheKnownOnes() {
    assertEquals(setOf(EntryTrigger.Swipe, EntryTrigger.Quiet), stored.pickedTriggers)
  }

  @Test
  fun pickingTriggersKeepsUnknownOnesAndTheStoredOrder() {
    val picked = stored.withTriggers(setOf(EntryTrigger.Quiet, EntryTrigger.Normal))

    assertEquals(listOf("someday", "quiet", "normal"), picked.triggers)
  }

  @Test
  fun anEntryWithoutTriggersIsSentOnEveryOne() {
    assertTrue(EntryTrigger.entries.all { LorebookEntryFields().sentOn(it) })
  }

  @Test
  fun anEntryWithTriggersIsSentOnlyOnThose() {
    assertTrue(stored.sentOn(EntryTrigger.Swipe))
    assertFalse(stored.sentOn(EntryTrigger.Normal))
  }
}
