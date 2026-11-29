package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.personas.PersonaPrompts
import dev.marzahn.gloriana.logic.presets.PresetRepository

internal class ChatSettingTargets(
  private val personas: PersonaPrompts,
  private val presets: PresetRepository,
  private val connections: ConnectionLookup,
) {
  suspend fun exists(change: ChatSettingChange): Boolean = when (change) {
    is ChatSettingChange.Persona -> personas.persona(change.id) != null
    is ChatSettingChange.Preset -> presets.exists(change.id)
    is ChatSettingChange.Connection -> connections.exists(change.id)
  }
}
