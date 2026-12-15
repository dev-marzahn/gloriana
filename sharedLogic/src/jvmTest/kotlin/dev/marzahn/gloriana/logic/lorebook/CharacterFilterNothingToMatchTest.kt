package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.tags.tagKey
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CharacterFilterNothingToMatchTest {
  @Test
  fun emptyFilterAlwaysHasSomethingToMatch() {
    assertFalse(CharacterFilter().hasNothingToMatch(liveCharacterIds = emptySet(), libraryTagKeys = emptySet()))
  }

  @Test
  fun emptiedFilterHasNothingToMatchEvenWhileLoading() {
    assertTrue(CharacterFilter(emptied = true).hasNothingToMatch(liveCharacterIds = null, libraryTagKeys = null))
  }

  @Test
  fun excludeFilterNeverHasNothingToMatch() {
    val ghost = UuidV7IdFactory.newId()
    val filter = CharacterFilter(characterIds = listOf(ghost), tags = listOf("ImportedTag"), exclude = true)
    assertFalse(filter.hasNothingToMatch(liveCharacterIds = emptySet(), libraryTagKeys = emptySet()))
  }

  @Test
  fun includeFilterMatchesWhenAnyCharacterOrCanonicalLibraryTagExists() {
    val live = UuidV7IdFactory.newId()
    val gone = UuidV7IdFactory.newId()
    val libraryKeys = setOf(tagKey("Fantasy"))

    assertFalse(CharacterFilter(characterIds = listOf(live)).hasNothingToMatch(setOf(live), emptySet()))
    assertTrue(CharacterFilter(characterIds = listOf(gone)).hasNothingToMatch(setOf(live), emptySet()))
    assertFalse(CharacterFilter(tags = listOf("  fantasy ")).hasNothingToMatch(emptySet(), libraryKeys))
    assertTrue(CharacterFilter(tags = listOf("ImportedTag")).hasNothingToMatch(emptySet(), libraryKeys))
    assertFalse(
      CharacterFilter(characterIds = listOf(gone), tags = listOf("FANTASY"))
        .hasNothingToMatch(setOf(live), libraryKeys),
    )
  }

  @Test
  fun loadingSidesDoNotReportNothingToMatch() {
    val gone = UuidV7IdFactory.newId()
    assertFalse(
      CharacterFilter(characterIds = listOf(gone))
        .hasNothingToMatch(liveCharacterIds = null, libraryTagKeys = emptySet()),
    )
    assertFalse(
      CharacterFilter(tags = listOf("Fantasy"))
        .hasNothingToMatch(liveCharacterIds = emptySet(), libraryTagKeys = null),
    )
    assertTrue(
      CharacterFilter(tags = listOf("ImportedTag"))
        .hasNothingToMatch(liveCharacterIds = null, libraryTagKeys = emptySet()),
    )
  }
}
