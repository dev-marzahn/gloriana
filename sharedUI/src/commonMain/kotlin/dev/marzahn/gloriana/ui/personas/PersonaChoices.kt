package dev.marzahn.gloriana.ui.personas

import dev.marzahn.gloriana.logic.personas.Persona
import dev.marzahn.gloriana.logic.personas.PersonaLookup
import dev.marzahn.gloriana.logic.personas.PersonaRepository
import dev.marzahn.gloriana.ui.chats.PersonaPickerItems
import dev.marzahn.gloriana.ui.chats.PickerItem
import dev.marzahn.gloriana.ui.components.markedDefaultId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlin.uuid.Uuid

class PersonaChoices(personas: PersonaRepository, lookup: PersonaLookup) : PersonaPickerItems {
  override val items: Flow<List<PickerItem>> =
    combine(personas.personas(), lookup.default()) { all, defaultId ->
      val markedDefaultId = all.markedDefaultId(defaultId, Persona::id) { it.fields.name }
      all.map { it.item(markedDefaultId) }
    }
}

private fun Persona.item(markedDefaultId: Uuid?) =
  PickerItem(id, fields.name, fields.personaLabel.ifBlank { null }, id == markedDefaultId)
