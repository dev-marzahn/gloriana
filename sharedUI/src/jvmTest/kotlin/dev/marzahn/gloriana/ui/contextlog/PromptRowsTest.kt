package dev.marzahn.gloriana.ui.contextlog

import dev.marzahn.gloriana.logic.contextlog.CharacterPart
import dev.marzahn.gloriana.logic.contextlog.LogOrigin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class PromptRowsTest {
  private val main = placed(LogOrigin.PresetEntry("Main Prompt"), "Write the next reply.")
  private val note = placed(LogOrigin.Character(CharacterPart.CharacterNote), "Stay in the lighthouse.")

  @Test
  fun chatMessagesInARowFoldIntoOneHistoryAndAPlacedSectionStartsANewOne() {
    val first = greeting("The lamp is lit.")
    val second = fromYou("Hello.")
    val third = fromAda("Hello back.")

    val rows = promptRows(listOf(main, first, second, note, third))

    assertEquals(4, rows.size)
    assertEquals(listOf(first, second), assertIs<PromptRow.History>(rows[1]).messages)
    assertEquals(note.origin, assertIs<PromptRow.Section>(rows[2]).origin)
    assertEquals(listOf(third), assertIs<PromptRow.History>(rows[3]).messages)
  }

  @Test
  fun aHistoryCountsItsMessagesAndIsAnEstimateWhenOneOfThemIs() {
    val history = PromptRow.History(listOf(fromYou("Hi.", 4), fromAda("Hello.", 6).copy(count = estimated(6))))

    assertEquals(estimated(10), history.count)
  }

  @Test
  fun exampleMessagesInARowBecomeOneSectionWithTheirTextsAndCountsJoined() {
    val examples = LogOrigin.Character(CharacterPart.ExampleMessages)

    val rows = promptRows(listOf(placed(examples, "One.", 3), placed(examples, "Two.", 4), main))

    assertEquals(2, rows.size)
    val joined = assertIs<PromptRow.Section>(rows[0])
    assertEquals("One.\n\nTwo.", joined.text)
    assertEquals(exact(7), joined.count)
  }

  @Test
  fun otherPlacedSectionsInARowStaySeparate() {
    val rows = promptRows(listOf(main, main, note))

    assertEquals(3, rows.size)
  }
}
