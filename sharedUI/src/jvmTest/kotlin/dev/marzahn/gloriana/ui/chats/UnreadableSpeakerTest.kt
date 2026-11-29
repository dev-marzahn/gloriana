package dev.marzahn.gloriana.ui.chats

import androidx.room.execSQL
import androidx.room.useWriterConnection
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.ui.testing.LiveLibrary
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

class UnreadableSpeakerTest {
  @Test
  fun aChatWhoseCharacterCantBeReadStillNamesItAndDoesNotCallItDeleted() = LiveLibrary.use { library ->
    runBlocking {
      val chatId = library.startedChat()
      val characterId = checkNotNull(library.koin.get<ChatRepository>().chat(chatId).first()).characterIds.single()
      library.koin.get<GlorianaDatabase>().useWriterConnection {
        it.execSQL("UPDATE characters SET avatarHash = 'not a hash' WHERE id = X'${characterId.toHexString()}'")
      }

      val shown = withTimeout(10.seconds) {
        library.koin.get<ChatPageSource>().of(chatId).first { it is ChatPageState.Shown }
      }

      val speaker = assertIs<ChatPageState.Shown>(shown).page.speaker
      assertEquals(ChatSpeaker.Of(characterId, "Ada", avatarPath = null), speaker)
    }
  }
}
