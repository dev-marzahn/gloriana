package dev.marzahn.gloriana.ui.components

import dev.marzahn.gloriana.logic.characters.PronounForm
import dev.marzahn.gloriana.logic.characters.Pronouns
import dev.marzahn.gloriana.ui.state.DraftEdit

data class PronounEdit(val form: PronounForm, val text: String) : DraftEdit<Pronouns> {
  override fun applied(to: Pronouns) = form.setIn(to, text)

  override fun replaces(earlier: DraftEdit<Pronouns>) = earlier is PronounEdit && earlier.form == form
}
