package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterDeletes
import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.characters.DeleteResult
import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.lists.readChatsLeftImpact
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

enum class DeleteProgress { Idle, Confirming, Deleting, Failed }

sealed interface DeleteSubject {
  val id: Uuid

  data class Read(val character: Character) : DeleteSubject {
    override val id: Uuid get() = character.id
  }

  data class Unread(override val id: Uuid) : DeleteSubject
}

data class DeleteState(
  val progress: DeleteProgress = DeleteProgress.Idle,
  val impact: DeleteImpact = DeleteImpact.NoChats,
  val chatsOfIt: ChatsOfDeletedCharacter = ChatsOfDeletedCharacter.Keep,
) {
  val asking: Boolean get() = progress == DeleteProgress.Confirming || progress == DeleteProgress.Deleting

  val chatsOfItOnConfirm: ChatsOfDeletedCharacter
    get() = when (impact) {
      is DeleteImpact.LeavesChats -> chatsOfIt
      is DeleteImpact.MovesChats, DeleteImpact.NoChats, DeleteImpact.Unknown -> ChatsOfDeletedCharacter.Keep
    }
}

class CharacterDeletion(
  private val deletes: CharacterDeletes,
  private val messages: AppMessages,
  private val scope: CoroutineScope,
) {
  private val current = MutableStateFlow(DeleteState())
  private val deleted = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

  val state: StateFlow<DeleteState> = current.asStateFlow()
  val done: SharedFlow<Unit> = deleted.asSharedFlow()

  fun ask(characterId: Uuid) {
    scope.launch {
      val impact = readChatsLeftImpact { deletes.chatCount(characterId) }
      current.value = DeleteState(DeleteProgress.Confirming, impact)
    }
  }

  fun pick(chatsOfIt: ChatsOfDeletedCharacter) = current.update { it.copy(chatsOfIt = chatsOfIt) }

  fun cancel() {
    current.value = DeleteState()
  }

  fun forgetFailure() = current.update { if (it.progress == DeleteProgress.Failed) DeleteState() else it }

  fun confirm(characterId: Uuid, deletedMessage: String) {
    val asked = current.value
    current.value = asked.copy(progress = DeleteProgress.Deleting)
    scope.launch {
      when (deletes.delete(characterId, asked.chatsOfItOnConfirm)) {
        DeleteResult.Deleted, DeleteResult.Gone -> {
          messages.show(AppMessage(deletedMessage))
          current.value = DeleteState()
          deleted.emit(Unit)
        }
        DeleteResult.Failed -> current.value = DeleteState(DeleteProgress.Failed)
      }
    }
  }
}
