package dev.marzahn.gloriana.ui.personas

import dev.marzahn.gloriana.logic.personas.PersonaFields
import dev.marzahn.gloriana.ui.state.SameValue
import kotlin.uuid.Uuid

data class PersonaCopy(
  val fields: PersonaFields,
  val lorebooks: Set<Uuid>,
  val tags: List<String> = emptyList(),
) {
  companion object {
    val Blank = PersonaCopy(PersonaFields(name = ""), emptySet(), emptyList())

    val Same = SameValue<PersonaCopy> { one, other -> one.asSaved() == other.asSaved() }
  }
}

private fun PersonaCopy.asSaved(): PersonaCopy = copy(
  fields = fields.copy(pronouns = fields.pronouns.normalised()),
  tags = tags.map(String::trim).filter(String::isNotEmpty),
)
