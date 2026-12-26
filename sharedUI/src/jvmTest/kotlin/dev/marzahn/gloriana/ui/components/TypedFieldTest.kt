package dev.marzahn.gloriana.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TypedFieldTest {
  @Test
  fun aRequiredNumberIsBadWhenEmptyNegativeOrNotWhole() {
    val rule = FieldRule.RequiredNumber

    assertEquals(ReadField.Value(12), rule.read(" 12 "))
    assertEquals(ReadField.Bad, rule.read(""))
    assertEquals(ReadField.Bad, rule.read("-1"))
    assertEquals(ReadField.Bad, rule.read("+1"))
    assertEquals(ReadField.Bad, rule.read("1.5"))
    assertEquals(ReadField.Bad, rule.read("99999999999"))
  }

  @Test
  fun aNumberOutsideItsRangeIsBadButStillANumber() {
    val rule = FieldRule.NumberWithin(0..100)

    listOf("150" to 150.0, "-5" to -5.0, "99999999999" to 99_999_999_999.0).forEach { (text, number) ->
      assertEquals(ReadField.Bad, rule.read(text))
      assertEquals(number, rule.numberIn(text))
    }
    listOf("", "+5", "1.5", "4x").forEach { assertEquals(null, rule.numberIn(it)) }
  }

  @Test
  fun anOptionalNumberLeftEmptyIsUnset() {
    val rule = FieldRule.OptionalNumber

    assertEquals(ReadField.Value(null), rule.read(""))
    assertEquals("", rule.show(null))
    assertEquals("3", rule.show(3))
  }

  @Test
  fun anOffWhenEmptyNumberReadsEmptyAsZeroAndShowsZeroAsEmpty() {
    val rule = FieldRule.OffWhenEmpty

    assertEquals(ReadField.Value(0), rule.read(""))
    assertEquals("", rule.show(0))
    assertEquals("2", rule.show(2))
  }

  @Test
  fun aRequiredNameTrimsAndRefusesBlankText() {
    val rule = FieldRule.RequiredName

    assertEquals(ReadField.Value("Main Prompt"), rule.read(" Main Prompt "))
    assertEquals(ReadField.Bad, rule.read(""))
    assertEquals(ReadField.Bad, rule.read("   "))
    assertEquals("Main Prompt", rule.show("Main Prompt"))
  }

  @Test
  fun aBadTextStaysWhileOtherFieldsAreEdited() {
    val number = TypedField(FieldRule.RequiredNumber, 12)
    number.typed("12a")

    number.follow(12, UnsavedEdits.Held)

    assertEquals("12a", number.text)
    assertTrue(number.isBad)
  }

  @Test
  fun aBadTextStaysWhenAnEditBringsTheDraftBackToTheSavedOne() {
    val number = TypedField(FieldRule.RequiredNumber, 12)
    number.typed("12a")

    number.follow(12, UnsavedEdits.Held)
    number.follow(12, UnsavedEdits.Held)

    assertEquals("12a", number.text)
  }

  @Test
  fun discardingTheEditsResetsABadText() {
    val number = TypedField(FieldRule.RequiredNumber, 12)
    number.typed("12a")
    number.askToFix(AskToFix.KeepFocus)

    number.follow(12, UnsavedEdits.Dropped)

    assertEquals("12", number.text)
    assertFalse(number.isBad)
    assertFalse(number.showsError)
  }

  @Test
  fun theValueIsWhatTheTextReadsAs() {
    val number = TypedField(FieldRule.RequiredNumber, 12)

    number.typed("7")
    assertEquals(7, number.value)

    number.typed("7a")
    assertEquals(null, number.value)
  }

  @Test
  fun askingToFixWithFocusAlsoAsksForFocus() {
    val number = TypedField(FieldRule.RequiredNumber, 12)
    number.typed("x")

    number.askToFix(AskToFix.KeepFocus)
    assertFalse(number.wantsFocus)

    number.askToFix(AskToFix.TakeFocus)
    assertTrue(number.wantsFocus)
    assertTrue(number.showsError)
  }

  @Test
  fun aStoredValueThatMovesReplacesTheText() {
    val number = TypedField(FieldRule.RequiredNumber, 12)
    number.typed("12a")

    number.follow(4, UnsavedEdits.Held)

    assertEquals("4", number.text)
  }

  @Test
  fun aBadTextStaysWhenTheNumberTypedOnTheWayToItIsStoredLate() {
    val chance = TypedField(FieldRule.NumberWithin(0..100), 100)
    listOf("1", "15", "150").forEach { chance.typed(it) }

    chance.follow(1, UnsavedEdits.Held)
    chance.follow(15, UnsavedEdits.Held)
    assertEquals("150", chance.text)

    chance.follow(100, UnsavedEdits.Dropped)
    assertEquals("100", chance.text)
  }

  @Test
  fun aGoodTextThatReadsAsTheStoredValueIsKeptAsTyped() {
    val number = TypedField(FieldRule.RequiredNumber, 12)
    number.typed(" 12")

    number.follow(12, UnsavedEdits.Dropped)

    assertEquals(" 12", number.text)
  }

  @Test
  fun theErrorShowsOnlyOnceAskedAndTypingClearsIt() {
    val number = TypedField(FieldRule.RequiredNumber, 12)
    number.typed("x")
    assertFalse(number.showsError)

    number.askToFix(AskToFix.KeepFocus)
    assertTrue(number.showsError)

    number.typed("xy")
    assertFalse(number.showsError)
  }
}
