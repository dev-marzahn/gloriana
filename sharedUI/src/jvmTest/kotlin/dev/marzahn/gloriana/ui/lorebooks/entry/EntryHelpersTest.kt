package dev.marzahn.gloriana.ui.lorebooks.entry

import dev.marzahn.gloriana.logic.lorebook.EntryPosition
import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.ui.components.UnsavedEdits
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class EntryHelpersTest {
  @Test
  fun aCommaTurnsWhatCameBeforeItIntoChips() {
    val typed = chipsTyped("pier, rope,ha")

    assertEquals(listOf("pier", "rope"), typed.chips)
    assertEquals("ha", typed.typing)
  }

  @Test
  fun textWithoutACommaStaysTyped() {
    val typed = chipsTyped("pie")

    assertEquals(emptyList(), typed.chips)
    assertEquals("pie", typed.typing)
  }

  @Test
  fun chipsAreTrimmedAndNeitherEmptyNorRepeated() {
    assertEquals(listOf("anchor", "pier"), listOf("anchor").withChips(chipsIn(" pier ,, anchor, pier ")))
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
    assertEquals("weather,tide,fog", fields.changingGroups { it + "fog" }.group)
  }

  @Test
  fun groupsKeepTheirSpellingWhenNoneIsAddedOrRemoved() {
    val fields = LorebookEntryFields(group = "weather, tide")

    assertEquals("weather, tide", fields.changingGroups { it.withChips(listOf("tide")) }.group)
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
  fun aHalfTypedChanceIsNotSavedByTurningTheChanceOff() {
    val saved = LorebookEntryFields(probability = 40)
    val numbers = EntryNumbers(saved)
    var draft = saved
    val input = EntryInput(Uuid.random(), saved, numbers, enabled = true) { change -> draft = draft.change() }
    listOf("1", "15", "150").forEach { input.type(numbers.chance, it) }
    draft = draft.copy(useProbability = false)
    numbers.follow(draft, UnsavedEdits.Held)

    assertEquals(15, draft.probability)
    assertFalse(numbers.check(draft))
    assertFalse(numbers.checkOnLeave(draft, saved))
    assertTrue(numbers.unfoldAsked)

    input.type(numbers.chance, "60")

    assertTrue(numbers.check(draft))
    assertEquals(60, draft.probability)
  }

  @Test
  fun aStoredChanceOutsideItsRangeBlocksSaveAndLetsAnUntouchedPageGo() {
    val saved = LorebookEntryFields(probability = 150)
    val numbers = EntryNumbers(saved)
    val edited = saved.copy(order = 7)

    assertEquals("150", numbers.chance.number.text)
    assertFalse(numbers.holdsOnLeave(saved, saved))
    assertTrue(numbers.checkOnLeave(saved, saved))
    assertFalse(numbers.check(saved))
    assertTrue(numbers.check(saved.copy(useProbability = false)))
    val reopened = EntryNumbers(edited)
    assertTrue(reopened.holdsOnLeave(edited, saved))
    assertFalse(reopened.checkOnLeave(edited, saved))
  }

  @Test
  fun pickingASuggestionLeavesNoChipSelected() {
    val typing = ChipTyping()
    var chips = listOf("anchor")
    typing.backspaceOnEmpty(chips) { change -> chips = change(chips) }
    assertTrue(typing.lastSelected)

    typing.pick("pier") { change -> chips = change(chips) }

    assertFalse(typing.lastSelected)
    assertEquals(listOf("anchor", "pier"), chips)
  }

  @Test
  fun committingTheTypedTextLeavesNoChipSelected() {
    val typing = ChipTyping()
    var chips = listOf("anchor")
    typing.backspaceOnEmpty(chips) { change -> chips = change(chips) }
    assertTrue(typing.lastSelected)

    typing.commit { change -> chips = change(chips) }

    assertFalse(typing.lastSelected)
    assertEquals(listOf("anchor"), chips)
  }

  @Test
  fun aBadDepthCountsOnlyWhenTheEntryGoesAtADepth() {
    val atDepth = LorebookEntryFields(position = EntryPosition.AtDepth)
    val numbers = EntryNumbers(atDepth)
    numbers.depth.number.typed("")

    assertTrue(numbers.holdsOnLeave(atDepth, atDepth))
    assertFalse(numbers.holdsOnLeave(atDepth.copy(position = EntryPosition.Outlet), atDepth))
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
