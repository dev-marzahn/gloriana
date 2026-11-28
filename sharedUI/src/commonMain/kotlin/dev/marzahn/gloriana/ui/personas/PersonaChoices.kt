package dev.marzahn.gloriana.ui.personas

import dev.marzahn.gloriana.logic.personas.Persona
import dev.marzahn.gloriana.logic.personas.PersonaRepository
import dev.marzahn.gloriana.ui.chats.PersonaPickerItems
import dev.marzahn.gloriana.ui.chats.PickerItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlin.uuid.Uuid

class PersonaChoices(private val personas: PersonaRepository) : PersonaPickerItems {
  override val items: Flow<List<PickerItem>> =
    combine(personas.personas(), personas.defaultPersona()) { all, defaultId -> all.map { it.item(defaultId) } }
}

private fun Persona.item(defaultId: Uuid?) =
  PickerItem(id, fields.name, fields.personaLabel.ifBlank { null }, id == defaultId)
