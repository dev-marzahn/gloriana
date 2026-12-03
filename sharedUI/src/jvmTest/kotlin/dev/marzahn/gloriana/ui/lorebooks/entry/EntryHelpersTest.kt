package dev.marzahn.gloriana.ui.lorebooks.entry

import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.ui.components.UnsavedEdits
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
  fun groupsSplitAtCommasAndJoinBack() {
    val fields = LorebookEntryFields(group = "weather, tide,,")

    assertEquals(listOf("weather", "tide"), fields.groups)
    assertEquals("weather,tide,fog", fields.withGroups(listOf("weather", "tide", "fog")).group)
  }

  @Test
  fun eachNumberFollowsItsOwnField() {
    val saved = LorebookEntryFields(order = 12, sticky = 3)
    val numbers = EntryNumbers(saved)
    numbers.order.number.typed("12a")

    numbers.follow(saved.copy(sticky = 5), UnsavedEdits.Held)

    assertEquals("12a", numbers.order.number.text)
    assertEquals("5", numbers.sticky.number.text)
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
    numbers.depth.number.typed("")

    assertTrue(numbers.anyBad(atDepth))
    assertFalse(numbers.anyBad(atDepth.copy(position = EntryPosition.Outlet)))
  }

  @Test
  fun aBadFoldedNumberAsksToUnfoldAndTakesFocus() {
    val fields = LorebookEntryFields(position = EntryPosition.Outlet)
    val numbers = EntryNumbers(fields)
    numbers.weight.number.typed("x")

    assertFalse(numbers.check(fields))
    assertTrue(numbers.unfoldAsked)
    assertTrue(numbers.weight.number.wantsFocus)
    assertTrue(numbers.weight.number.showsError)
  }

  @Test
  fun aBadVisibleNumberTakesFocusFirstWithoutUnfolding() {
    val fields = LorebookEntryFields(position = EntryPosition.Outlet)
    val numbers = EntryNumbers(fields)
    numbers.order.number.typed("")
    numbers.weight.number.typed("x")

    assertFalse(numbers.check(fields))
    assertFalse(numbers.unfoldAsked)
    assertTrue(numbers.order.number.wantsFocus)
    assertFalse(numbers.weight.number.wantsFocus)
    assertTrue(numbers.weight.number.showsError)
  }
}
