package dev.marzahn.gloriana.logic.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ChatTitleTest {
  @Test
  fun whiteSpaceAtBothEndsIsTrimmedAndTheRestKeptAsTyped() {
    assertEquals("A  walk", valid("  A  walk \t").text)
  }

  @Test
  fun aLineBreakBecomesASpace() {
    assertEquals("A walk with Ada", valid(listOf("A walk", "with\r", "Ada", "").joinToString("\n")).text)
    assertEquals("A walk with Ada", ChatTitle.oneLine("A\rwalk with Ada"))
  }

  @Test
  fun aLineSeparatorBecomesASpace() {
    assertEquals("A walk with Ada", ChatTitle.oneLine("A walk${Char(LINE_SEPARATOR)}with Ada"))
  }

  @Test
  fun aParagraphSeparatorBecomesASpace() {
    assertEquals("A walk with Ada", ChatTitle.oneLine("A walk${Char(PARAGRAPH_SEPARATOR)}with Ada"))
  }

  @Test
  fun anEmptyOrAllWhiteSpaceTitleIsRefused() {
    assertEquals(ChatTitleCheck.Empty, ChatTitle.check(""))
    assertEquals(ChatTitleCheck.Empty, ChatTitle.check(" \n\t "))
  }

  @Test
  fun aHundredCodePointsAfterTrimmingIsTheMost() {
    assertEquals(100, ChatTitle.check(" " + "a".repeat(100) + " ").length)
    assertIs<ChatTitleCheck.Valid>(ChatTitle.check("a".repeat(100)))
    assertEquals(ChatTitleCheck.TooLong(101), ChatTitle.check("a".repeat(101)))
  }

  @Test
  fun aCharacterOutsideTheBasicPlaneCountsOnce() {
    val crowns = String(Character.toChars(CROWN)).repeat(100)

    assertEquals(200, crowns.length)
    assertEquals(ChatTitleCheck.Valid(valid(crowns), 100), ChatTitle.check(crowns))
    assertEquals(ChatTitleCheck.TooLong(101), ChatTitle.check(crowns + "a"))
  }

  private fun valid(typed: String): ChatTitle = assertIs<ChatTitleCheck.Valid>(ChatTitle.check(typed)).title
}

private const val CROWN = 0x1F451
