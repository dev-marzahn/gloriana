package dev.marzahn.gloriana.ui.characters

import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.ui.chats.startedChat
import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

class CharacterDeletionTest {
  private fun LiveLibrary.deletion(scope: CoroutineScope) = CharacterDeletion(koin.get(), koin.get(), scope)

  private suspend fun CharacterDeletion.asked(characterId: Uuid): DeleteState {
    ask(characterId)
    return withTimeout(10.seconds) { state.first { it.progress == DeleteProgress.Confirming } }
  }

  @Test
  fun aChatCountThatCannotBeReadAsksWithAnUnknownImpact() = LiveLibrary.use { library ->
    runBlocking {
      val chats = library.koin.get<ChatRepository>()
      val characterId = checkNotNull(chats.chat(library.startedChat()).first()).characterIds.single()
      library.makeUnreadable("chat_characters")

      assertEquals(DeleteImpact.Unknown, library.deletion(this).asked(characterId).impact)
      library.makeReadableAgain("chat_characters")
    }
  }

  @Test
  fun confirmingAfterAnUnknownCountKeepsTheChats() = LiveLibrary.use { library ->
    runBlocking {
      val chats = library.koin.get<ChatRepository>()
      val chatId = library.startedChat()
      val characterId = checkNotNull(chats.chat(chatId).first()).characterIds.single()
      val deletion = library.deletion(this)
      library.makeUnreadable("chat_characters")
      deletion.asked(characterId)
      library.makeReadableAgain("chat_characters")

      deletion.pick(ChatsOfDeletedCharacter.Delete)
      val stored = library.koin.get<CharacterRepository>().storedCharacter(characterId).first()
      deletion.confirm(assertIs<StoredCharacter.Readable>(stored).character.id, deletedMessage = "Deleted")
      withTimeout(10.seconds) { deletion.state.first { it.progress == DeleteProgress.Idle } }

      assertEquals(emptyList(), checkNotNull(chats.chat(chatId).first()).characterIds)
    }
  }
}
