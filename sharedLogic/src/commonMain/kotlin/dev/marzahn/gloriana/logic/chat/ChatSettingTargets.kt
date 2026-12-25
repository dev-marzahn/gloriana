package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.app.ShippedDefaultsAtStart
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.personas.PersonaLookup
import dev.marzahn.gloriana.logic.presets.PresetLookup
import kotlinx.coroutines.flow.first

internal class ChatSettingTargets(
  private val personas: PersonaLookup,
  private val presets: PresetLookup,
  private val connections: ConnectionLookup,
  private val shippedDefaults: ShippedDefaultsAtStart,
) {
  suspend fun exists(change: ChatSettingChange): Boolean = when (change) {
    is ChatSettingChange.Persona -> personas.exists(change.id)
    is ChatSettingChange.Preset -> presets.exists(change.id)
    is ChatSettingChange.Connection -> connections.exists(change.id)
  }

  suspend fun defaults(): NewChatDefaults {
    shippedDefaults.written.await()
    return NewChatDefaults(
      personaId = personas.default().first(),
      presetId = presets.default().first(),
      connectionId = connections.default().first(),
    )
  }
}
