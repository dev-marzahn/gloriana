package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.presets.PresetLookup
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.PresetSummary
import dev.marzahn.gloriana.ui.connections.hostOf
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.joined_by_dot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

class ChoiceLists(
  val personas: List<PickerItem>,
  val presets: List<PickerItem>,
  val connections: List<PickerItem>,
) {
  fun of(kind: PickerKind): List<PickerItem> = when (kind) {
    PickerKind.Persona -> personas
    PickerKind.Preset -> presets
    PickerKind.Connection -> connections
  }

  fun picked(kind: PickerKind, picks: Picks): PickerItem? = of(kind).firstOrNull { it.id == picks[kind] }
}

interface PersonaPickerItems {
  val items: Flow<List<PickerItem>>
}

class ChatChoices(
  personas: PersonaPickerItems,
  private val presets: PresetRepository,
  private val presetLookup: PresetLookup,
  private val connections: ConnectionRepository,
  private val connectionLookup: ConnectionLookup,
) {
  val lists: Flow<ChoiceLists> = combine(personas.items, presetItems(), connectionItems(), ::ChoiceLists)

  private fun presetItems(): Flow<List<PickerItem>> =
    combine(presets.presets(), presetLookup.default()) { all, defaultId -> all.map { it.item(defaultId) } }

  private fun connectionItems(): Flow<List<PickerItem>> =
    combine(connections.connections(), connectionLookup.default(), ::Pair)
      .map { (all, defaultId) -> all.map { it.item(defaultId) } }
}

private fun PresetSummary.item(defaultId: Uuid?) = PickerItem(id, name, null, id == defaultId)

private suspend fun Connection.item(defaultId: Uuid?) = PickerItem(
  id,
  fields.name,
  getString(Res.string.joined_by_dot, fields.model, hostOf(fields.baseUrl)),
  id == defaultId,
)
