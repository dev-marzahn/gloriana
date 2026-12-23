package dev.marzahn.gloriana.ui.components

import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.delete
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals

class FieldTextTest {
  private val harbor = TextFieldValue("Harbor", TextRange(6))
  private val harbors = TextFieldValue("Harbors", TextRange(7))
  private val reported = mutableListOf<FieldEdit>()
  private val field = FieldText(harbor, reported::add)

  private val reportedValues get() = reported.map { it.after }

  private fun edit(change: TextFieldBuffer.() -> Unit) = field.state.edit {
    change()
    with(field.reportsTyping) { transformInput() }
  }

  private fun type(letters: String) = edit { append(letters) }

  private fun editUnreported(letters: String) = field.state.edit { append(letters) }

  private fun ownerHolds(owned: TextFieldValue, answer: PageAnswer = PageAnswer.Later()) =
    field.follow(field.shown, owned, answer, field.focused, reported::add)

  private fun lateOwnerHolds(vararg texts: String) = texts.forEach { text ->
    ownerHolds(if (text == field.shown.text) field.shown else TextFieldValue(text, TextRange(text.length)))
  }

  private fun focus() {
    field.focused = true
  }

  private fun leave() {
    field.focused = false
  }

  @Test
  fun `letters typed before a late owner answers all stay, with the caret after the last`() {
    focus()
    type("s")
    lateOwnerHolds("Harbor")
    type(" a")
    lateOwnerHolds("Harbor", "Harbors")
    type("t")

    val typed = TextFieldValue("Harbors at", TextRange(10))
    assertEquals(typed, field.shown)
    lateOwnerHolds("Harbors a", "Harbors at")
    assertEquals(typed, field.shown)
    assertEquals(typed, reportedValues.last())
  }

  @Test
  fun `a letter typed in the middle before a late owner answers keeps its place and the caret`() {
    focus()
    edit { selection = TextRange(3) }
    ownerHolds(field.shown)
    edit { replace(3, 3, "x") }
    lateOwnerHolds("Harbor")
    edit { replace(4, 4, "y") }
    lateOwnerHolds("Harbor", "Harxbor", "Harxybor")

    assertEquals(TextFieldValue("Harxybor", TextRange(5)), field.shown)
  }

  @Test
  fun `a letter deleted before a late owner answers stays deleted, even when it was just typed`() {
    focus()
    type("s")
    edit { delete(6, 7) }
    lateOwnerHolds("Harbor", "Harbors")
    type("x")
    lateOwnerHolds("Harbor", "Harborx")

    val typed = TextFieldValue("Harborx", TextRange(7))
    assertEquals(typed, field.shown)
    assertEquals(typed, reportedValues.last())
  }

  @Test
  fun `an undo before a late owner answers stays, and the owner ends on it`() {
    focus()
    type("s")
    field.take(UndoStep.Undo)
    lateOwnerHolds("Harbor", "Harbors")

    assertEquals("Harbor", field.shown.text)
    assertEquals("Harbor", reportedValues.last().text)
  }

  @Test
  fun `a text a late owner changes or sets by itself replaces what was typed`() {
    focus()
    type("s")
    lateOwnerHolds("Harbor", "HARBORS")
    assertEquals("HARBORS", field.shown.text)

    type("x")
    lateOwnerHolds("HARBORSx", "")
    assertEquals("", field.shown.text)
  }

  @Test
  fun `typing a late owner refused is taken back on leaving the field`() {
    focus()
    type("s")
    lateOwnerHolds("Harbor")
    leave()
    lateOwnerHolds("Harbor")

    assertEquals(harbor, field.shown)
  }

  @Test
  fun `an owner that answers at once takes refused typing back while the field is focused`() {
    val chips = FieldText(harbor, reported::add, PageAnswer.AtOnce)
    chips.focused = true
    chips.state.edit {
      append(",")
      with(chips.reportsTyping) { transformInput() }
    }
    chips.follow(chips.shown, harbor, PageAnswer.AtOnce, chips.focused, reported::add)

    assertEquals(harbor, chips.shown)
  }

  @Test
  fun `a clear stays after a late owner skipped answers to a letter typed, deleted and typed again`() {
    focus()
    edit { delete(0, 6) }
    lateOwnerHolds("")
    type("a")
    edit { delete(0, 1) }
    type("a")
    lateOwnerHolds("a")
    field.enter(TextFieldValue())
    lateOwnerHolds("a", "")

    assertEquals("", field.shown.text)
    assertEquals("", reportedValues.last().text)
  }

  @Test
  fun `a late answer to a caret move leaves the caret where it was moved since`() {
    focus()
    edit { selection = TextRange(5) }
    edit { selection = TextRange(4) }
    ownerHolds(TextFieldValue("Harbor", TextRange(5)))
    edit { replace(selection.min, selection.max, "x") }

    assertEquals(TextFieldValue("Harbxor", TextRange(5)), field.shown)
  }

  @Test
  fun `typing reaches the owner at once, with its caret`() {
    type("s")

    assertEquals(listOf(harbors), reportedValues)
  }

  @Test
  fun `an edit back to the text last drawn is a text change too, but a caret move is not`() {
    type("s")
    edit { delete(6, 7) }
    edit { selection = TextRange(3) }

    assertEquals(listOf("Harbors", "Harbor", null), reported.map { it.newText })
  }

  @Test
  fun `typing the owner accepts stays and is reported once`() {
    type("s")
    ownerHolds(harbors)

    assertEquals(harbors, field.shown)
    assertEquals(listOf(harbors), reportedValues)
  }

  @Test
  fun `typing a late owner refuses is taken back while the field keeps focus, and typing goes on`() {
    focus()
    type("s")
    ownerHolds(harbor)
    ownerHolds(harbor, PageAnswer.Later(refusals = 1))
    assertEquals(harbor, field.shown)

    type("x")
    ownerHolds(harbor, PageAnswer.Later(refusals = 1))
    assertEquals("Harborx", field.shown.text)
  }

  @Test
  fun `a value the owner sets replaces the text and moves the caret`() {
    ownerHolds(TextFieldValue("Old Harbor", TextRange(3)))

    assertEquals(TextFieldValue("Old Harbor", TextRange(3)), field.shown)
    assertEquals(emptyList(), reportedValues)
  }

  @Test
  fun `a change that skipped every report reaches the owner instead of being lost`() {
    editUnreported("s")
    ownerHolds(harbor)

    assertEquals(listOf(harbors), reportedValues)
    assertEquals(harbors, field.shown)
  }
}
