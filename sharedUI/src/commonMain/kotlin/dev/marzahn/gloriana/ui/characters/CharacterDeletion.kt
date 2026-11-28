package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.characters.Character
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.characters.DeleteResult
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyWriter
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.getString
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private val StopWait = 5.seconds

enum class DeleteProgress { Idle, Confirming, Deleting, Failed }

data class DeleteState(
  val progress: DeleteProgress = DeleteProgress.Idle,
  val chats: Int = 0,
  val chatsOfIt: ChatsOfDeletedCharacter = ChatsOfDeletedCharacter.Keep,
) {
  val asking: Boolean get() = progress == DeleteProgress.Confirming || progress == DeleteProgress.Deleting
}

class CharacterDeletion(
  private val characters: CharacterRepository,
  private val chats: ChatRepository,
  private val replies: ReplyWriter,
  private val messages: AppMessages,
  private val scope: CoroutineScope,
) {
  private val current = MutableStateFlow(DeleteState())
  private val deleted = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

  val state: StateFlow<DeleteState> = current.asStateFlow()
  val done: SharedFlow<Unit> = deleted.asSharedFlow()

  fun ask(characterId: Uuid) {
    scope.launch {
      val count = failingAs(null) { characters.chatsWith(characterId) }
      current.value = count?.let { DeleteState(DeleteProgress.Confirming, it) } ?: DeleteState(DeleteProgress.Failed)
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
      val stopped = asked.chats == 0 || repliesStopped(character.id)
      val result = if (stopped) characters.delete(character.id, asked.chatsOfIt) else DeleteResult.Failed
      when (result) {
        DeleteResult.Deleted, DeleteResult.Gone -> {
          messages.show(AppMessage(getString(Res.string.snack_deleted, character.fields.name)))
          current.value = DeleteState()
          deleted.emit(Unit)
        }
        DeleteResult.Failed -> current.value = DeleteState(DeleteProgress.Failed)
      }
    }
  }

  private suspend fun repliesStopped(characterId: Uuid): Boolean {
    val ids = failingAs(null) {
      chats.chats().first().filter { it.characterId == characterId }.map { it.id }
    } ?: return false
    ids.forEach(replies::stop)
    val settled = withTimeoutOrNull(StopWait) {
      replies.replies.first { live -> ids.none { live[it] is LiveReply.Writing } }
    }
    return settled != null
  }
}
