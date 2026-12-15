package dev.marzahn.gloriana.logic.search

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SearchTextTest {
  @Test
  fun blankInputReturnsEmpty() {
    assertEquals(ParsedSearchText.Empty, parseSearchText(""))
    assertEquals(ParsedSearchText.Empty, parseSearchText("   \t\n  "))
  }

  @Test
  fun latinWordsAreQuotedWithPrefixStarAndStrippedQuotes() {
    assertEquals(
      ParsedSearchText.Fts("\"Kestr*\""),
      parseSearchText("Kestr"),
    )
    assertEquals(
      ParsedSearchText.Fts("\"AND*\" \"OR*\" \"NOT*\" \"quoted*\" \"-quote:*\" \"(parentheses)*\""),
      parseSearchText("AND OR NOT \"quoted\" -quote: (parentheses)"),
    )
  }

  @Test
  fun cjkInputSwitchesToSubstringTerms() {
    assertEquals(
      ParsedSearchText.Substring(listOf("灯台の物")),
      parseSearchText("灯台の物"),
    )
    assertEquals(
      ParsedSearchText.Substring(listOf("星野", "astronomy")),
      parseSearchText("星野 astronomy"),
    )
    assertEquals(
      ParsedSearchText.Substring(listOf("日本")),
      parseSearchText("日本 -"),
    )
    assertEquals(
      ParsedSearchText.NoMatch,
      parseSearchText("・"),
    )
  }

  @Test
  fun punctuationOnlyInputReturnsNoMatchWithoutUsingLike() {
    assertEquals(
      ParsedSearchText.NoMatch,
      parseSearchText("---"),
    )
    assertEquals(
      ParsedSearchText.Fts("\"foo*\""),
      parseSearchText("foo ()"),
    )
  }

  @Test
  fun punctuationOnlyTokensAreDroppedWhileKeepingFtsForRemainingWords() {
    assertEquals(
      ParsedSearchText.Fts("\"Oren*\" \"Holt*\""),
      parseSearchText("Oren - Holt"),
    )
    assertEquals(
      ParsedSearchText.Fts("\"Éva*\""),
      parseSearchText("Éva &"),
    )
  }

  @Test
  fun likePatternEscapesWildcardsAndBackslash() {
    assertEquals("%100\\%\\_a\\\\b%", likePattern("100%_a\\b"))
  }

  @Test
  fun cjkDetectionCoversScriptsAndSupplementaryIdeographs() {
    assertTrue(containsCjk("灯台"))
    assertTrue(containsCjk("ひらがな"))
    assertTrue(containsCjk("カタカナ"))
    assertTrue(containsCjk("한글"))
    assertTrue(containsCjk("\uD840\uDC00"))
    assertFalse(containsCjk("Élodie café 123"))
  }
}
