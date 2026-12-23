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

  private fun ownerHolds(owned: TextFieldValue) = field.follow(field.shown, owned, reported::add)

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
  fun `typing the owner refuses is taken back`() {
    type("s")
    ownerHolds(harbor)

    assertEquals(harbor, field.shown)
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
