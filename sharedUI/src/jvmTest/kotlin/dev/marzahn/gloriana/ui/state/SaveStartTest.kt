package dev.marzahn.gloriana.ui.state

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SaveStartTest {
  @Test
  fun aStartedSaveWritesItsDraftAndHasNoRefusal() {
    val written = mutableListOf<String>()
    val refusal = SaveStart.Started("draft").refusalOrWrite<String, String> { written.add(it) }
    assertNull(refusal)
    assertEquals(listOf("draft"), written)
  }

  @Test
  fun aRefusedSaveWritesNothingAndGivesItsReason() {
    val written = mutableListOf<String>()
    val refusal = SaveStart.Refused("no name").refusalOrWrite<String, String> { written.add(it) }
    assertEquals("no name", refusal)
    assertTrue(written.isEmpty())
  }

  @Test
  fun aSaveThatNeverStartedWritesNothingAndHasNoRefusal() {
    val written = mutableListOf<String>()
    val start: SaveStart<String, String>? = null
    assertNull(start.refusalOrWrite { written.add(it) })
    assertTrue(written.isEmpty())
  }
}
