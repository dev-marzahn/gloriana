package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.connection.api.ExampleSide
import kotlin.test.Test
import kotlin.test.assertEquals

class ExampleDialogueTest {
  private val speakers = ExampleSpeakers("Sam", "Ada")

  private fun dialogue(block: String) = speakers.dialogue(block).map { it.speaker.side to it.text }

  @Test
  fun aTurnRunsUntilTheOtherSpeakerTakesALine() {
    assertEquals(
      listOf(ExampleSide.User to "Hi\nSam: still me", ExampleSide.Character to "Hello"),
      dialogue("Sam: Hi\nSam: still me\nAda: Hello"),
    )
  }

  @Test
  fun linesBeforeTheFirstSpeakerOpenTheFirstTurn() {
    assertEquals(listOf(ExampleSide.Character to "A note\n Hello"), dialogue("A note\nAda: Hello"))
  }

  @Test
  fun aBlockWithNoSpeakerLineHasNoTurns() {
    assertEquals(emptyList(), dialogue("Just prose."))
  }
}
