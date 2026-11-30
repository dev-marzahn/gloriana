package dev.marzahn.gloriana.logic.chat

import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.characters.DeleteResult
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class RenameChatTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun aRenamedChatKeepsItsTitleAfterARestart() = runTest {
    val chatId = ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character(name = "Ada")))

      assertEquals(ChatRenameResult.Renamed, library.renamed(chat.id, "A walk with Ada"))

      assertEquals(chat.copy(title = "A walk with Ada"), library.stored(chat.id))
      chat.id
    }

    ChatLibrary(directory).use { reopened ->
      assertEquals("A walk with Ada", reopened.stored(chatId).title)
      assertEquals(listOf("A walk with Ada"), reopened.repository.chats().first().map { it.title })
    }
  }

  @Test
  fun aRenameSticksWhenTheCharacterIsDeletedAndTheChatKept() = runTest {
    ChatLibrary(directory).use { library ->
      val ada = library.character(name = "Ada")
      val chat = library.started(library.newChat(ada))
      library.renamed(chat.id, "A walk with Ada")

      assertEquals(DeleteResult.Deleted, library.characters.deletes.delete(ada.id, ChatsOfDeletedCharacter.Keep))

      assertEquals("A walk with Ada", library.stored(chat.id).title)
      assertEquals(ChatRenameResult.Renamed, library.renamed(chat.id, "Ada's last walk"))
      assertEquals("Ada's last walk", library.stored(chat.id).title)
    }
  }

  @Test
  fun aChatDeletedMeanwhileSaysSo() = runTest {
    ChatLibrary(directory).use { library ->
      assertEquals(ChatRenameResult.ChatGone, library.renamed(Uuid.random(), "A walk with Ada"))
    }
  }

  @Test
  fun aFailedWriteKeepsTheOldTitle() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character(name = "Ada")))
      library.faults.failing = ChatWritePoint.TitleWritten

      assertEquals(ChatRenameResult.Failed, library.renamed(chat.id, "A walk with Ada"))

      assertEquals("Ada", library.stored(chat.id).title)
    }
  }

  @Test
  fun aWriteThatRunsOutOfSpaceSaysStorageFull() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character(name = "Ada")))
      library.faults.failing = ChatWritePoint.TitleWritten
      library.faults.failure = { IOException("No space left on device") }

      assertEquals(ChatRenameResult.StorageFull, library.renamed(chat.id, "A walk with Ada"))

      assertEquals("Ada", library.stored(chat.id).title)
    }
  }
}
