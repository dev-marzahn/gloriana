package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterDeletes
import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.characters.DeleteResult
import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.lists.readDeleteImpact
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.snack_deleted
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

enum class DeleteProgress { Idle, Confirming, Deleting, Failed }

data class DeleteState(
  val progress: DeleteProgress = DeleteProgress.Idle,
  val impact: DeleteImpact = DeleteImpact.NoChats,
  val chatsOfIt: ChatsOfDeletedCharacter = ChatsOfDeletedCharacter.Keep,
) {
  val asking: Boolean get() = progress == DeleteProgress.Confirming || progress == DeleteProgress.Deleting

  val chatsOfItOnConfirm: ChatsOfDeletedCharacter
    get() = when (impact) {
      is DeleteImpact.MovesChats -> chatsOfIt
      DeleteImpact.NoChats, DeleteImpact.Unknown -> ChatsOfDeletedCharacter.Keep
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
      val impact = readDeleteImpact({ deletes.chatCount(characterId) }) { DeleteImpact.MovesChats(it, movingTo = null) }
      current.value = DeleteState(DeleteProgress.Confirming, impact)
    }
  }

  fun pick(chatsOfIt: ChatsOfDeletedCharacter) = current.update { it.copy(chatsOfIt = chatsOfIt) }

  fun cancel() {
    current.value = DeleteState()
  }

  fun confirm(character: Character) {
    val asked = current.value
    current.value = asked.copy(progress = DeleteProgress.Deleting)
    scope.launch {
      when (deletes.delete(character.id, asked.chatsOfItOnConfirm)) {
        DeleteResult.Deleted, DeleteResult.Gone -> {
          messages.show(AppMessage(getString(Res.string.snack_deleted, character.fields.name)))
          current.value = DeleteState()
          deleted.emit(Unit)
        }
        DeleteResult.Failed -> current.value = DeleteState(DeleteProgress.Failed)
      }
    }
  }
}
