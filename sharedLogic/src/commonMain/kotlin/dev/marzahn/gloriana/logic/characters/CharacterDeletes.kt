package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.ProblemLog
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.generation.LiveReplies
import dev.marzahn.gloriana.logic.storage.ChatsWithCharacter
import kotlinx.coroutines.async
import kotlin.uuid.Uuid

class CharacterDeletes internal constructor(
  private val characters: CharacterRepository,
  private val chats: ChatsWithCharacter,
  private val live: LiveReplies,
  private val scope: ApplicationScope,
  private val problemLog: ProblemLog,
) {
  suspend fun chatCount(characterId: Uuid): Int = chats.ids(characterId).size

  suspend fun delete(characterId: Uuid, chatsOfIt: ChatsOfDeletedCharacter): DeleteResult =
    scope.async { deleteWithRepliesStopped(characterId, chatsOfIt) }.await()

  private suspend fun deleteWithRepliesStopped(characterId: Uuid, chatsOfIt: ChatsOfDeletedCharacter): DeleteResult {
    val claimed = failingAs({ error ->
      problemLog.record("character delete chat lookup failed", error)
      null
    }) { chats.ids(characterId) } ?: return DeleteResult.Failed
    live.claimStoppingReplies(claimed)
    return try {
      val deleted = when (chatsOfIt) {
        ChatsOfDeletedCharacter.Keep -> emptySet()
        ChatsOfDeletedCharacter.Delete -> claimed
      }
      characters.delete(characterId, deleted).also { result ->
        if (result != DeleteResult.Failed) {
          live.changeSettled { it - deleted }
          live.heldFailures.forgetChats(deleted)
        }
      }
    } finally {
      live.release(claimed)
    }
  }
}
