package dev.marzahn.gloriana.ui.components

import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.tags.Tag
import dev.marzahn.gloriana.logic.tags.TagWithCount
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TagVocabularyTest {
  private val known = KnownTags.Loaded(listOf(TagWithCount(Tag(UuidV7IdFactory.newId(), "Fantasy"), count = 2)))

  @Test
  fun openVocabularyAddsCanonicalOrNewTagAndShowsAddNewOption() {
    val vocabulary = TagVocabulary.Open(known)
    assertEquals(listOf("Fantasy"), addTagNormalized(emptyList(), "  fantasy ", vocabulary))
    assertEquals(listOf("Sci-Fi"), addTagNormalized(emptyList(), " Sci-Fi ", vocabulary))
    assertTrue(vocabulary.isKnown("Imported"))

    val menu = tagMenuModel("Sci-Fi", emptyList(), enabled = true, dismissed = false, vocabulary)
    assertTrue(menu.showAddNew)
    assertTrue(menu.expanded)
  }

  @Test
  fun libraryOnlyVocabularyRejectsUnknownTagsAndKeepsTypedInputOnCommit() {
    val vocabulary = TagVocabulary.LibraryOnly(library = known, unknownTagMessage = "Not a Tag in your library")
    assertEquals(emptyList(), addTagNormalized(emptyList(), "zzzq", vocabulary))
    assertEquals(listOf("Fantasy"), addTagNormalized(emptyList(), "  fantasy ", vocabulary))
    assertFalse(vocabulary.isKnown("Imported"))
    assertTrue(vocabulary.isKnown("  FANTASY "))

    val menu = tagMenuModel("zzzq", emptyList(), enabled = true, dismissed = false, vocabulary)
    assertFalse(menu.showAddNew)
    assertFalse(menu.expanded)

    val state = TagsInputState().apply { typing = "zzzq" }
    var committed: List<String>? = null
    state.commit("zzzq", vocabulary) { change -> committed = change(emptyList()) }
    assertEquals("zzzq", state.typing)
    assertEquals(null, committed)

    state.commit("fantasy", vocabulary) { change -> committed = change(emptyList()) }
    assertEquals("", state.typing)
    assertEquals(listOf("Fantasy"), committed)
  }

  @Test
  fun twoTagsTypedInARowAreBothAddedToTheTagsAsLastEntered() {
    val vocabulary = TagVocabulary.Open(known)
    val state = TagsInputState()
    var tags = listOf("Mystery")

    handleTypedTagValue(state, "fantasy,", vocabulary) { change -> tags = change(tags) }
    handleTypedTagValue(state, "Sea,", vocabulary) { change -> tags = change(tags) }

    assertEquals(listOf("Mystery", "Fantasy", "Sea"), tags)
  }

  @Test
  fun unloadedLibraryOnlyVocabularyTreatsExistingTagsAsKnownUntilLoaded() {
    val loading = TagVocabulary.LibraryOnly(KnownTags.Loading, unknownTagMessage = "Not a Tag in your library")
    assertTrue(loading.isKnown("Fantasy"))
  }
}
