package dev.marzahn.gloriana.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TypedNumberTest {
  @Test
  fun aRequiredNumberIsBadWhenEmptyNegativeOrNotWhole() {
    val rule = NumberRule.Required

    assertEquals(ReadNumber.Value(12), rule.read(" 12 "))
    assertEquals(ReadNumber.Bad, rule.read(""))
    assertEquals(ReadNumber.Bad, rule.read("-1"))
    assertEquals(ReadNumber.Bad, rule.read("+1"))
    assertEquals(ReadNumber.Bad, rule.read("1.5"))
    assertEquals(ReadNumber.Bad, rule.read("99999999999"))
  }

  @Test
  fun anOptionalNumberLeftEmptyIsUnset() {
    val rule = NumberRule.Optional

    assertEquals(ReadNumber.Value(null), rule.read(""))
    assertEquals("", rule.show(null))
    assertEquals("3", rule.show(3))
  }

  @Test
  fun anOffWhenEmptyNumberReadsEmptyAsZeroAndShowsZeroAsEmpty() {
    val rule = NumberRule.OffWhenEmpty

    assertEquals(ReadNumber.Value(0), rule.read(""))
    assertEquals("", rule.show(0))
    assertEquals("2", rule.show(2))
  }

  @Test
  fun aBadTextStaysWhileOtherFieldsAreEdited() {
    val number = TypedNumber(NumberRule.Required, 12)
    number.typed("12a")

    number.follow(12, UnsavedEdits.Held)

    assertEquals("12a", number.text)
    assertTrue(number.isBad)
  }

  @Test
  fun aBadTextStaysWhenAnEditBringsTheDraftBackToTheSavedOne() {
    val number = TypedNumber(NumberRule.Required, 12)
    number.typed("12a")

    number.follow(12, UnsavedEdits.Held)
    number.follow(12, UnsavedEdits.Held)

    assertEquals("12a", number.text)
  }

  @Test
  fun discardingTheEditsResetsABadText() {
    val number = TypedNumber(NumberRule.Required, 12)
    number.typed("12a")
    number.askToFix(AskToFix.KeepFocus)

    number.follow(12, UnsavedEdits.Dropped)

    assertEquals("12", number.text)
    assertFalse(number.isBad)
    assertFalse(number.showsError)
  }

  @Test
  fun theValueIsWhatTheTextReadsAs() {
    val number = TypedNumber(NumberRule.Required, 12)

    number.typed("7")
    assertEquals(7, number.value)

    number.typed("7a")
    assertEquals(null, number.value)
  }

  @Test
  fun askingToFixWithFocusAlsoAsksForFocus() {
    val number = TypedNumber(NumberRule.Required, 12)
    number.typed("x")

    number.askToFix(AskToFix.KeepFocus)
    assertFalse(number.wantsFocus)

    number.askToFix(AskToFix.TakeFocus)
    assertTrue(number.wantsFocus)
    assertTrue(number.showsError)
  }

  @Test
  fun aStoredValueThatMovesReplacesTheText() {
    val number = TypedNumber(NumberRule.Required, 12)
    number.typed("12a")

    number.follow(4, UnsavedEdits.Held)

    assertEquals("4", number.text)
  }

  @Test
  fun aGoodTextThatReadsAsTheStoredValueIsKeptAsTyped() {
    val number = TypedNumber(NumberRule.Required, 12)
    number.typed(" 12")

    number.follow(12, UnsavedEdits.Dropped)

    assertEquals(" 12", number.text)
  }

  @Test
  fun theErrorShowsOnlyOnceAskedAndTypingClearsIt() {
    val number = TypedNumber(NumberRule.Required, 12)
    number.typed("x")
    assertFalse(number.showsError)

    number.askToFix(AskToFix.KeepFocus)
    assertTrue(number.showsError)

    number.typed("xy")
    assertFalse(number.showsError)
  }
}
