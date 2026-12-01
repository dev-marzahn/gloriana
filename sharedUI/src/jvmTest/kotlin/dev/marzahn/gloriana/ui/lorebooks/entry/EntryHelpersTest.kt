package dev.marzahn.gloriana.ui.lorebooks.entry

import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EntryHelpersTest {
  @Test
  fun aCommaTurnsWhatCameBeforeItIntoChips() {
    val typed = chipsTyped(listOf("anchor"), "pier, rope,ha")

    assertEquals(listOf("anchor", "pier", "rope"), typed.chips)
    assertEquals("ha", typed.typing)
  }

  @Test
  fun textWithoutACommaStaysTyped() {
    val typed = chipsTyped(listOf("anchor"), "pie")

    assertEquals(listOf("anchor"), typed.chips)
    assertEquals("pie", typed.typing)
  }

  @Test
  fun chipsAreTrimmedAndNeitherEmptyNorRepeated() {
    assertEquals(listOf("anchor", "pier"), listOf("anchor").withChips(" pier ,, anchor, pier "))
  }

  @Test
  fun suggestionsMatchAnywhereIgnoringCaseAndSkipChipsAlreadyAdded() {
    val choices = listOf("Mara", "Tamar", "Omar", "Lena")

    assertEquals(listOf("Tamar", "Omar"), suggestionsFor("MAR", choices, chips = listOf("Mara")))
  }

  @Test
  fun suggestionsNeedSomethingTypedAndStopAtFive() {
    val choices = (1..8).map { "Mara $it" }

    assertEquals(emptyList(), suggestionsFor("  ", choices, emptyList()))
    assertEquals(choices.take(5), suggestionsFor("mara", choices, emptyList()))
  }

  @Test
  fun aRequiredNumberIsBadWhenEmptyNegativeOrNotWhole() {
    val rule = NumberRule.required(EntryNumberFields.Order)

    assertEquals(ReadNumber.Value(12), rule.read(" 12 "))
    assertEquals(ReadNumber.Bad, rule.read(""))
    assertEquals(ReadNumber.Bad, rule.read("-1"))
    assertEquals(ReadNumber.Bad, rule.read("1.5"))
  }

  @Test
  fun anOptionalNumberLeftEmptyIsUnset() {
    val rule = NumberRule.optional(EntryNumberFields.Sticky)

    assertEquals(ReadNumber.Value(null), rule.read(""))
    assertEquals("", rule.show(null))
    assertEquals("3", rule.show(3))
  }

  @Test
  fun anOffWhenEmptyNumberReadsEmptyAsZeroAndShowsZeroAsEmpty() {
    val rule = NumberRule.offWhenEmpty(EntryNumberFields.DelayUntilRecursion)

    assertEquals(ReadNumber.Value(0), rule.read(""))
    assertEquals("", rule.show(0))
    assertEquals("2", rule.show(2))
  }

  @Test
  fun groupsSplitAtCommasAndJoinBack() {
    val fields = LorebookEntryFields(group = "weather, tide,,")

    assertEquals(listOf("weather", "tide"), fields.groups)
    assertEquals("weather,tide,fog", fields.withGroups(listOf("weather", "tide", "fog")).group)
  }

  @Test
  fun aBadNumberGoesBackToTheSavedOneWhenTheDraftIsSavedAgain() {
    val saved = LorebookEntryFields(order = 12)
    val numbers = EntryNumbers(saved)
    numbers.order.typed("12a")

    numbers.follow(saved, UnsavedEdits.Dropped)

    assertEquals("12", numbers.order.text)
    assertFalse(numbers.order.isBad)
  }

  @Test
  fun aBadNumberStaysWhileOtherFieldsAreEdited() {
    val saved = LorebookEntryFields(order = 12)
    val numbers = EntryNumbers(saved)
    numbers.order.typed("12a")

    numbers.follow(saved.copy(content = "Docks"), UnsavedEdits.Held)

    assertEquals("12a", numbers.order.text)
  }

  @Test
  fun aBadNumberStaysWhenAnEditBringsTheDraftBackToTheSavedOne() {
    val saved = LorebookEntryFields(order = 12)
    val numbers = EntryNumbers(saved)
    numbers.order.typed("12a")

    numbers.follow(saved.copy(content = "Docks"), UnsavedEdits.Held)
    numbers.follow(saved, UnsavedEdits.Held)

    assertEquals("12a", numbers.order.text)
  }

  @Test
  fun pickingASuggestionLeavesNoChipSelected() {
    val typing = ChipTyping()
    val chips = listOf("anchor")
    typing.backspaceOnEmpty(chips)
    assertTrue(typing.lastSelected)

    typing.pick(chips, "pier")

    assertFalse(typing.lastSelected)
  }

  @Test
  fun committingTheTypedTextLeavesNoChipSelected() {
    val typing = ChipTyping()
    val chips = listOf("anchor")
    typing.backspaceOnEmpty(chips)
    assertTrue(typing.lastSelected)

    typing.commit(chips)

    assertFalse(typing.lastSelected)
  }

  @Test
  fun aBadDepthCountsOnlyWhenTheEntryGoesAtADepth() {
    val atDepth = LorebookEntryFields(position = EntryPosition.AtDepth)
    val numbers = EntryNumbers(atDepth)
    numbers.depth.typed("")

    assertTrue(numbers.anyBad(atDepth))
    assertFalse(numbers.anyBad(atDepth.copy(position = EntryPosition.Outlet)))
  }

  @Test
  fun aBadFoldedNumberAsksToUnfoldAndTakesFocus() {
    val fields = LorebookEntryFields(position = EntryPosition.Outlet)
    val numbers = EntryNumbers(fields)
    numbers.weight.typed("x")

    assertFalse(numbers.check(fields))
    assertTrue(numbers.unfoldAsked)
    assertTrue(numbers.weight.wantsFocus)
    assertTrue(numbers.weight.showsError)
  }

  @Test
  fun aBadVisibleNumberTakesFocusFirstWithoutUnfolding() {
    val fields = LorebookEntryFields(position = EntryPosition.Outlet)
    val numbers = EntryNumbers(fields)
    numbers.order.typed("")
    numbers.weight.typed("x")

    assertFalse(numbers.check(fields))
    assertFalse(numbers.unfoldAsked)
    assertTrue(numbers.order.wantsFocus)
    assertFalse(numbers.weight.wantsFocus)
    assertTrue(numbers.weight.showsError)
  }
}
