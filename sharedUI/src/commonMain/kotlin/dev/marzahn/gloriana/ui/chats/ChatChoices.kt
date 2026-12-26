package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.presets.PresetLookup
import dev.marzahn.gloriana.logic.presets.PresetRepository
import dev.marzahn.gloriana.logic.presets.PresetSummary
import dev.marzahn.gloriana.ui.components.markedDefaultId
import dev.marzahn.gloriana.ui.connections.hostOf
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebookSource
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.joined_by_dot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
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

class ChosenForChat(val lists: ChoiceLists, val connection: Connection?, val lorebooks: ChatLorebooks)

class ChatChoices(
  personas: PersonaPickerItems,
  private val presets: PresetRepository,
  private val presetLookup: PresetLookup,
  private val connections: ConnectionRepository,
  connectionLookup: ConnectionLookup,
  private val lorebooks: ChatLorebookSource,
) {
  val lists: Flow<ChoiceLists> = combine(
    personas.items,
    presetItems(),
    connectionPickerItems(connections, connectionLookup),
    ::ChoiceLists,
  )

  fun of(chat: Chat): Flow<ChosenForChat> =
    combine(lists, connectionOf(chat.connectionId), lorebooks.of(chat), ::ChosenForChat)

  private fun connectionOf(id: Uuid?): Flow<Connection?> = id?.let(connections::connection) ?: flowOf(null)

  private fun presetItems(): Flow<List<PickerItem>> =
    combine(presets.presets(), presetLookup.default()) { all, defaultId ->
      val markedDefaultId = all.markedDefaultId(defaultId, PresetSummary::id, PresetSummary::name)
      all.map { it.item(markedDefaultId) }
    }
}

internal fun connectionPickerItems(
  connections: ConnectionRepository,
  connectionLookup: ConnectionLookup,
): Flow<List<PickerItem>> = combine(connections.connections(), connectionLookup.default(), ::Pair)
  .map { (all, defaultId) ->
    val markedDefaultId = all.markedDefaultId(defaultId, Connection::id) { it.fields.name }
    all.map { it.item(markedDefaultId) }
  }

private fun PresetSummary.item(markedDefaultId: Uuid?) = PickerItem(id, name, null, id == markedDefaultId)

private suspend fun Connection.item(markedDefaultId: Uuid?) = PickerItem(
  id,
  fields.name,
  getString(Res.string.joined_by_dot, fields.model, hostOf(fields.baseUrl)),
  id == markedDefaultId,
)
