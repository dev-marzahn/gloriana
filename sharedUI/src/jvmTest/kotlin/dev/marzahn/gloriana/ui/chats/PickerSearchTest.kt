package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.ui.components.rangeOf
import dev.marzahn.gloriana.ui.picker.PickerCurrent
import dev.marzahn.gloriana.ui.picker.PickerList
import dev.marzahn.gloriana.ui.picker.PickerOptions
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.picker_in_this_chat
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.uuid.Uuid

class PickerSearchTest {
  private val wren = PickerItem(Uuid.random(), "Wren", "A quiet archivist", showDefaultMark = true)
  private val oren = PickerItem(Uuid.random(), "Oren", null, showDefaultMark = false)
  private val items = listOf(wren, oren)

  private fun optionsWithCurrent(currentId: Uuid?) = pickerOptions(items, currentId, Res.string.picker_in_this_chat)

  @Test
  fun aBlankQueryBrowsesEveryItemWithTheCurrentOneApartUnderItsHeading() {
    val list = assertIs<PickerList.Browsing<PickerItem>>(optionsWithCurrent(oren.id).listFor("  "))
    assertSame(oren, list.current?.item)
    assertEquals(Res.string.picker_in_this_chat, list.current?.heading)
    assertEquals(items, list.all)
    assertEquals(2, list.total)
  }

  @Test
  fun aQueryMatchesNamesIgnoringCaseAndKeepsTheTotal() {
    val list = assertIs<PickerList.Searching<PickerItem>>(optionsWithCurrent(null).listFor(" REN "))
    assertEquals("REN", list.query)
    assertEquals(listOf(wren, oren), list.matches.map { it.item })
    assertEquals(1..3, list.matches.first().inName)
    assertEquals(2, list.total)
  }

  @Test
  fun aQueryMatchesTheLineWhenTheNameDoesNot() {
    val list = assertIs<PickerList.Searching<PickerItem>>(optionsWithCurrent(null).listFor("archivist"))
    val match = list.matches.single()
    assertSame(wren, match.item)
    assertNull(match.inName)
    assertEquals(8..16, match.inLine)
  }

  @Test
  fun optionsWithoutACurrentSlotBrowseEveryItemWithNoneApart() {
    val options = PickerOptions(items, key = { it.id }, name = { it.name }, line = { it.line })
    val list = assertIs<PickerList.Browsing<PickerItem>>(options.listFor(""))
    assertNull(list.current)
    assertEquals(items, list.all)
    assertEquals(listOf(false, false), items.map(options::isCurrent))
  }

  @Test
  fun aQueryNothingMatchesFindsNothing() {
    val list = assertIs<PickerList.Searching<PickerItem>>(optionsWithCurrent(null).listFor("zebra"))
    assertEquals(emptyList(), list.matches)
  }

  @Test
  fun aMatchNearTheStartKeepsTheWholeText() {
    val snippet = snippetAround("The tide came in.", 4..7)
    assertEquals("The tide came in.", snippet.text)
    assertEquals(4..7, snippet.match)
  }

  @Test
  fun aMatchFarInCutsTheTextAtAWordAndShiftsTheMatch() {
    val text = "The lighthouse keeper climbed the long stairs every night to find the lamp burning"
    val match = checkNotNull(text.rangeOf("lamp"))
    val snippet = snippetAround(text, match)
    assertEquals("…stairs every night to find the lamp burning", snippet.text)
    assertEquals("lamp", snippet.text.substring(checkNotNull(snippet.match)))
  }

  @Test
  fun aLeadingOptionBrowsesFirstAndParticipatesInSearch() {
    val leading = PickerItem(Uuid.NIL, "Current chat", "Each chat's own Connection", showDefaultMark = false)
    val options = PickerOptions(
      items,
      key = { it.id },
      name = { it.name },
      line = { it.line },
      current = PickerCurrent(heading = null) { it.id == leading.id },
      leading = leading,
    )
    val browsing = assertIs<PickerList.Browsing<PickerItem>>(options.listFor(""))
    assertSame(leading, browsing.leading)
    assertEquals(2, browsing.total)
    assertEquals(true, options.isCurrent(leading))

    val matchedLeading = assertIs<PickerList.Searching<PickerItem>>(options.listFor("current"))
    assertEquals(listOf(leading), matchedLeading.matches.map { it.item })
    assertEquals(3, matchedLeading.total)

    val noMatch = assertIs<PickerList.Searching<PickerItem>>(options.listFor("zebra"))
    assertEquals(emptyList(), noMatch.matches)
    assertEquals(3, noMatch.total)
  }

  @Test
  fun noMatchKeepsTheWholeText() {
    val snippet = snippetAround("Plain text", null)
    assertEquals("Plain text", snippet.text)
    assertNull(snippet.match)
  }
}
