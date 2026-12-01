package dev.marzahn.gloriana.ui.lorebooks.attach

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.lorebook.AttachResult
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.DetachResult
import dev.marzahn.gloriana.logic.lorebook.LorebookItem
import dev.marzahn.gloriana.logic.lorebook.LorebookRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

enum class LorebookChange { Attach, Detach }

data class LorebookChangeFailure(val lorebookName: String, val change: LorebookChange)

data class CharacterLorebookGroup(val characterName: String, val lorebooks: List<LorebookItem>)

data class ChatLorebooks(
  val thisChat: List<LorebookItem>,
  val fromCharacters: List<CharacterLorebookGroup>,
  val fromPersona: List<LorebookItem>,
  val everywhere: List<LorebookItem>,
  val all: List<LorebookItem>,
  val failure: LorebookChangeFailure?,
) {
  val count: Int
    get() = thisChat.size + fromCharacters.sumOf { it.lorebooks.size } + fromPersona.size + everywhere.size

  fun choices(chatTitle: String) = AttachChoices(all, thisChat.mapTo(HashSet()) { it.id }, chatTitle)

  fun named(id: Uuid): LorebookItem? = all.firstOrNull { it.id == id }

  companion object {
    val None = ChatLorebooks(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), failure = null)

    fun listedOnce(
      thisChat: List<LorebookItem>,
      fromCharacters: List<CharacterLorebookGroup>,
      fromPersona: List<LorebookItem>,
      all: List<LorebookItem>,
      failure: LorebookChangeFailure?,
    ): ChatLorebooks {
      val listed = HashSet<Uuid>()
      fun List<LorebookItem>.notListedYet() = filter { listed.add(it.id) }
      return ChatLorebooks(
        thisChat.notListedYet(),
        fromCharacters.map { it.copy(lorebooks = it.lorebooks.notListedYet()) },
        fromPersona.notListedYet(),
        all.filter { it.global }.notListedYet(),
        all,
        failure,
      )
    }
  }
}

class ChatLorebookSource(
  private val lorebooks: LorebookRepository,
  private val characters: CharacterRepository,
  private val edits: ChatLorebookEdits,
) {
  fun of(chat: Chat): Flow<ChatLorebooks> = combine(
    lorebooks.attachedTo(AttachTarget.Chat(chat.id)),
    groupsOf(chat.characterIds),
    lorebooks.attachedTo(AttachTarget.Persona(chat.personaId)),
    lorebooks.lorebooks(),
    edits.failure(chat.id),
    ChatLorebooks::listedOnce,
  )

  private fun groupsOf(characterIds: List<Uuid>): Flow<List<CharacterLorebookGroup>> = when {
    characterIds.isEmpty() -> flowOf(emptyList())
    else -> combine(characterIds.map(::groupOf)) { groups -> groups.filterNotNull() }
  }

  private fun groupOf(characterId: Uuid): Flow<CharacterLorebookGroup?> = combine(
    characters.storedCharacter(characterId),
    lorebooks.attachedTo(AttachTarget.Character(characterId)),
  ) { stored, attached -> stored?.let { CharacterLorebookGroup(it.name, attached) } }
}

class ChatLorebookEdits(private val lorebooks: LorebookRepository, private val scope: ApplicationScope) {
  private val failures = MutableStateFlow<Map<Uuid, LorebookChangeFailure>>(emptyMap())

  fun failure(chatId: Uuid): Flow<LorebookChangeFailure?> = failures.map { it[chatId] }.distinctUntilChanged()

  fun forgetFailure(chatId: Uuid) = failures.update { it - chatId }

  fun make(chatId: Uuid, lorebook: LorebookItem, change: LorebookChange) {
    forgetFailure(chatId)
    scope.launch {
      if (!made(AttachTarget.Chat(chatId), lorebook.id, change)) {
        failures.update { it + (chatId to LorebookChangeFailure(lorebook.name, change)) }
      }
    }
  }

  private suspend fun made(chat: AttachTarget.Chat, lorebookId: Uuid, change: LorebookChange): Boolean = when (change) {
    LorebookChange.Attach -> lorebooks.attach(lorebookId, chat) == AttachResult.Attached
    LorebookChange.Detach -> lorebooks.detach(lorebookId, chat) == DetachResult.Detached
  }
}
