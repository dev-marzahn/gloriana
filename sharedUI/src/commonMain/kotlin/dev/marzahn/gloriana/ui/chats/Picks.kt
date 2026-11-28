package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatSettingChange
import kotlin.uuid.Uuid

data class Picks(val personaId: Uuid?, val presetId: Uuid?, val connectionId: Uuid?) {
  operator fun get(kind: PickerKind): Uuid? = when (kind) {
    PickerKind.Persona -> personaId
    PickerKind.Preset -> presetId
    PickerKind.Connection -> connectionId
  }

  fun with(kind: PickerKind, id: Uuid?): Picks = when (kind) {
    PickerKind.Persona -> copy(personaId = id)
    PickerKind.Preset -> copy(presetId = id)
    PickerKind.Connection -> copy(connectionId = id)
  }
}

fun PickerKind.change(id: Uuid): ChatSettingChange = when (this) {
  PickerKind.Persona -> ChatSettingChange.Persona(id)
  PickerKind.Preset -> ChatSettingChange.Preset(id)
  PickerKind.Connection -> ChatSettingChange.Connection(id)
}

val Chat.picks: Picks get() = Picks(personaId, presetId, connectionId)
