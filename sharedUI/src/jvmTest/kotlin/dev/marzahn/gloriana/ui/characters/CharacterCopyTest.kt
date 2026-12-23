package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.logic.characters.CharacterDraft
import dev.marzahn.gloriana.logic.characters.CharacterFields
import dev.marzahn.gloriana.logic.characters.CharacterNote
import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.logic.roles.PromptRole
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CharacterCopyTest {
  private val storedNote = CharacterNote("Stays in the tower.", 7, PromptRole.User)

  private val draft = CharacterDraft(
    CharacterFields(
      name = "Ada",
      description = "A mathematician.",
      alternateGreetings = listOf("Hi", "Hello"),
      groupOnlyGreetings = listOf("Hello, all"),
      characterNote = storedNote,
    ),
    Pronouns(subject = "she"),
    "maths, history",
  )

  private val copy = CharacterCopy.of(draft)

  private fun CharacterCopy.after(vararg edits: CharacterEdit) = edits.fold(this) { copy, edit -> edit.applied(copy) }

  private fun CharacterCopy.texts(list: GreetingList) = greetings(list).map(Greeting::text)

  @Test
  fun anUntouchedCopySavesAsTheDraftItCameFrom() {
    assertEquals(draft, copy.toSaved())
  }

  @Test
  fun anUntouchedNoteIsSavedAsTheStoredOneItself() {
    assertSame(storedNote, copy.toSaved()?.fields?.characterNote)
  }

  @Test
  fun eachEditLandsInItsOwnField() {
    val edited = copy.after(
      CharacterEdit.SetText(CharacterText.Scenario, "A ball."),
      CharacterEdit.SetPronoun(PronounForm.Objective, "her"),
      CharacterEdit.SetTags("maths"),
      CharacterEdit.SetNoteText("Now in the garden."),
      CharacterEdit.SetDepth("2"),
      CharacterEdit.SetRole(PromptRole.Assistant),
    )

    val saved = checkNotNull(edited.toSaved())
    assertEquals("A ball.", saved.fields.scenario)
    assertEquals("A mathematician.", saved.fields.description)
    assertEquals(Pronouns(subject = "she", objective = "her"), saved.pronouns)
    assertEquals("maths", saved.tagsText)
    assertEquals(CharacterNote("Now in the garden.", 2, PromptRole.Assistant), saved.fields.characterNote)
  }

  @Test
  fun aDepthThatIsNotAWholeNumberCannotBeSaved() {
    listOf("", "-1", "2.5", "two").forEach { depth ->
      val edited = copy.after(CharacterEdit.SetDepth(depth))
      assertTrue(edited.depthInvalid, depth)
      assertNull(edited.toSaved(), depth)
    }
  }

  @Test
  fun aBlankNameIsMissing() {
    assertTrue(copy.after(CharacterEdit.SetText(CharacterText.Name, "  ")).nameMissing)
    assertFalse(copy.nameMissing)
  }

  @Test
  fun greetingsAddMoveAndRemoveByKeyWithinTheirOwnList() {
    val added = copy.newGreetingKey
    val edited = copy.after(
      CharacterEdit.AddGreeting(GreetingList.Alternate, added),
      CharacterEdit.SetGreeting(GreetingList.Alternate, added, "Ahoy"),
      CharacterEdit.MoveGreeting(GreetingList.Alternate, added, 0),
      CharacterEdit.RemoveGreeting(GreetingList.Alternate, copy.greetings(GreetingList.Alternate).last().key),
    )

    assertEquals(listOf("Ahoy", "Hi"), edited.texts(GreetingList.Alternate))
    assertEquals(listOf("Hello, all"), edited.texts(GreetingList.Group))
  }

  @Test
  fun greetingsAddedOrEmptiedAndLeftEmptyAreDroppedOnSave() {
    val added = copy.newGreetingKey
    val edited = copy.after(
      CharacterEdit.AddGreeting(GreetingList.Alternate, added),
      CharacterEdit.SetGreeting(GreetingList.Alternate, copy.greetings(GreetingList.Alternate).first().key, " "),
      CharacterEdit.AddGreeting(GreetingList.Group, added - 1),
    )

    val saved = checkNotNull(edited.toSaved())
    assertEquals(listOf("Hello"), saved.fields.alternateGreetings)
    assertEquals(listOf("Hello, all"), saved.fields.groupOnlyGreetings)
  }

  @Test
  fun aGreetingTheCardAlreadyHadEmptyStaysWhereItIs() {
    val withEmpty = draft.copy(fields = draft.fields.copy(alternateGreetings = listOf("Hi", "", "Hello")))
    val moved = CharacterCopy.of(withEmpty).after(CharacterEdit.MoveGreeting(GreetingList.Alternate, 0, 2))

    assertEquals(listOf("", "Hello", "Hi"), moved.toSaved()?.fields?.alternateGreetings)
  }

  @Test
  fun aNewGreetingKeyIsNeverOneAlreadyInUse() {
    val first = copy.newGreetingKey
    val withFirst = copy.after(CharacterEdit.AddGreeting(GreetingList.Group, first))
    val keys = GreetingList.entries.flatMap(withFirst::greetings).map(Greeting::key)

    assertFalse(withFirst.newGreetingKey in keys)
  }

  @Test
  fun aMoveBeyondTheEndsStopsAtTheEnds() {
    val first = copy.greetings(GreetingList.Alternate).first().key
    val moved = copy.after(CharacterEdit.MoveGreeting(GreetingList.Alternate, first, 9))
    assertEquals(listOf("Hello", "Hi"), moved.texts(GreetingList.Alternate))
  }

  @Test
  fun copiesThatDifferOnlyInGreetingKeysOrUnsetPronounsAreTheSame() {
    val readded = copy.after(
      CharacterEdit.RemoveGreeting(GreetingList.Group, copy.greetings(GreetingList.Group).single().key),
      CharacterEdit.AddGreeting(GreetingList.Group, copy.newGreetingKey),
      CharacterEdit.SetGreeting(GreetingList.Group, copy.newGreetingKey, "Hello, all"),
      CharacterEdit.SetPronoun(PronounForm.Objective, ""),
    )

    assertTrue(CharacterCopy.Same.same(copy, readded))
    assertFalse(CharacterCopy.Same.same(copy, copy.after(CharacterEdit.SetTags("maths"))))
  }

  @Test
  fun laterTypingInTheSameFieldReplacesTheEarlierEdit() {
    val name = CharacterEdit.SetText(CharacterText.Name, "Ad")
    assertTrue(CharacterEdit.SetText(CharacterText.Name, "Ada").replaces(name))
    assertFalse(CharacterEdit.SetText(CharacterText.Nickname, "Ada").replaces(name))
    val added = CharacterEdit.AddGreeting(GreetingList.Alternate, -2)
    assertFalse(CharacterEdit.AddGreeting(GreetingList.Alternate, -1).replaces(added))
  }
}
