package dev.marzahn.gloriana.ui.components

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals

class FieldTextTest {
  private val harbor = TextFieldValue("Harbor", TextRange(6))
  private val harbors = TextFieldValue("Harbors", TextRange(7))
  private val reported = mutableListOf<TextFieldValue>()
  private val field = FieldText(harbor, reported::add)

  private fun type(letters: String) = field.state.edit {
    append(letters)
    with(field.reportsTyping) { transformInput() }
  }

  private fun editUnreported(letters: String) = field.state.edit { append(letters) }

  private fun ownerHolds(owned: TextFieldValue) = field.follow(field.shown, owned, reported::add)

  @Test
  fun `typing reaches the owner at once, with its caret`() {
    type("s")

    assertEquals(listOf(harbors), reported.toList())
  }

  @Test
  fun `typing the owner accepts stays and is reported once`() {
    type("s")
    ownerHolds(harbors)

    assertEquals(harbors, field.shown)
    assertEquals(listOf(harbors), reported.toList())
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
    assertEquals(emptyList(), reported.toList())
  }

  @Test
  fun `a change that skipped the typing report, as an undo does, reaches the owner instead of being lost`() {
    editUnreported("s")
    ownerHolds(harbor)

    assertEquals(listOf(harbors), reported.toList())
    assertEquals(harbors, field.shown)
  }
}
