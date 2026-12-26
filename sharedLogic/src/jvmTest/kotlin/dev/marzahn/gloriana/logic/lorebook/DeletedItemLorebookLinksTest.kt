package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.characters.DeleteResult
import dev.marzahn.gloriana.logic.chat.ChatDeleteResult
import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookAttachmentsEntityType
import dev.marzahn.gloriana.logic.lorebook.storage.LorebookTimedStatesEntityType
import dev.marzahn.gloriana.logic.personas.wren
import dev.marzahn.gloriana.logic.settings.DefaultedDeleteResult
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.variables.VariableWrite
import dev.marzahn.gloriana.logic.variables.VariableWrites
import dev.marzahn.gloriana.logic.variables.storage.ChatVariablesEntityType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals

class DeletedItemLorebookLinksTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun deletingACharacterRemovesItsAttachmentsAndKeepsItsLorebooks() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val bo = library.chats.character(name = "Bo")
      val harbor = library.created()
      library.repository.attach(harbor.id, AttachTarget.Character(ada.id))
      library.repository.attach(harbor.id, AttachTarget.Character(bo.id))

      assertEquals(DeleteResult.Deleted, library.chats.characters.deletes.delete(ada.id, ChatsOfDeletedCharacter.Keep))

      assertEquals(harbor, library.stored(harbor.id))
      assertEquals(emptyList(), library.repository.attachedTo(AttachTarget.Character(ada.id)).first())
      assertEquals(listOf(harbor.id), library.attachedIds(AttachTarget.Character(bo.id)))
      assertEquals(listOf(RowKey.JoinRow(harbor.id, ada.id)), library.tombstoneKeys(LorebookAttachmentsEntityType))
    }
  }

  @Test
  fun deletingACharacterTakesItOutOfEveryEntrysFilter() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val bo = library.chats.character(name = "Bo")
      val filter = CharacterFilter(listOf(ada.id, bo.id), tags = listOf("sailor"), exclude = true)
      val fields = LorebookEntryFields(keys = listOf("a"), characterFilter = filter)
      val filtered = LorebookEntry(UuidV7IdFactory.newId(), fields)
      val harbor = library.created(lorebook().copy(entries = listOf(filtered)))

      library.chats.characters.deletes.delete(ada.id, ChatsOfDeletedCharacter.Keep)

      val left = library.stored(harbor.id)?.entries?.single()?.fields?.characterFilter
      assertEquals(CharacterFilter(listOf(bo.id), tags = listOf("sailor"), exclude = true), left)
    }
  }

  @Test
  fun deletingTheLastCharacterOfAnIncludeFilterLeavesItMatchingNoChat() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val bo = library.chats.character(name = "Bo")
      val filter = CharacterFilter(listOf(ada.id))
      val fields = LorebookEntryFields(keys = listOf("a"), characterFilter = filter)
      val filtered = LorebookEntry(UuidV7IdFactory.newId(), fields)
      val harbor = library.created(lorebook().copy(entries = listOf(filtered)))

      library.chats.characters.deletes.delete(ada.id, ChatsOfDeletedCharacter.Keep)

      val left = library.stored(harbor.id)?.entries?.single()?.fields?.characterFilter
      assertEquals(CharacterFilter(emptied = true), left)
      assertEquals(false, left?.admits(ChatCast.of(setOf(bo.id), emptySet())))
    }
  }

  @Test
  fun deletingACharacterWithItsChatsRemovesTheChatsLinksToo() = runTest {
    LorebookLibrary(directory).use { library ->
      val ada = library.chats.character()
      val chat = library.chats.started(library.chats.newChat(ada))
      val harbor = library.created()
      library.repository.attach(harbor.id, AttachTarget.Character(ada.id))
      library.repository.attach(harbor.id, AttachTarget.Chat(chat.id))
      library.timedStates.replace(chat.id, listOf(sticky(harbor)))
      library.variables.write(chat.id, VariableWrites(chat = mapOf("mood" to VariableWrite.Set("calm"))))

      val deleted = library.chats.characters.deletes.delete(ada.id, ChatsOfDeletedCharacter.Delete)

      assertEquals(DeleteResult.Deleted, deleted)

      assertEquals(harbor, library.stored(harbor.id))
      assertEquals(emptyList(), library.repository.attachedTo(AttachTarget.Chat(chat.id)).first())
      assertEquals(emptyList(), library.timedStates.of(chat.id))
      assertEquals(emptyMap(), library.variables.chat(chat.id))
      assertEquals(
        setOf(RowKey.JoinRow(harbor.id, ada.id), RowKey.JoinRow(harbor.id, chat.id)),
        library.tombstoneKeys(LorebookAttachmentsEntityType).toSet(),
      )
    }
  }

  @Test
  fun deletingAChatRemovesItsAttachmentsTimedStateAndVariablesWithTombstones() = runTest {
    LorebookLibrary(directory).use { library ->
      val chat = library.chats.started(library.chats.newChat(library.chats.character()))
      val other = library.chats.started(library.chats.newChat(library.chats.character(name = "Bo")))
      val harbor = library.created()
      listOf(chat, other).forEach {
        library.repository.attach(harbor.id, AttachTarget.Chat(it.id))
        library.timedStates.replace(it.id, listOf(sticky(harbor)))
        library.variables.write(it.id, VariableWrites(chat = mapOf("mood" to VariableWrite.Set("calm"))))
      }

      assertEquals(ChatDeleteResult.Deleted, library.chats.repository.delete(chat.id))

      assertEquals(harbor, library.stored(harbor.id))
      assertEquals(emptyList(), library.repository.attachedTo(AttachTarget.Chat(chat.id)).first())
      assertEquals(emptyList(), library.timedStates.of(chat.id))
      assertEquals(emptyMap(), library.variables.chat(chat.id))
      assertEquals(listOf(harbor.id), library.repository.attachedTo(AttachTarget.Chat(other.id)).first().map { it.id })
      assertEquals(listOf(sticky(harbor)), library.timedStates.of(other.id))
      assertEquals(mapOf("mood" to "calm"), library.variables.chat(other.id))
      assertEquals(listOf(RowKey.JoinRow(harbor.id, chat.id)), library.tombstoneKeys(LorebookAttachmentsEntityType))
      assertEquals(1, library.tombstoneKeys(LorebookTimedStatesEntityType).size)
      assertEquals(1, library.tombstoneKeys(ChatVariablesEntityType).size)
    }
  }

  @Test
  fun aChatDeleteThatFailsAfterItsLinksWereRemovedKeepsThem() = runTest {
    LorebookLibrary(directory).use { library ->
      val chat = library.chats.started(library.chats.newChat(library.chats.character()))
      val harbor = library.created()
      library.repository.attach(harbor.id, AttachTarget.Chat(chat.id))
      library.timedStates.replace(chat.id, listOf(sticky(harbor)))
      library.variables.write(chat.id, VariableWrites(chat = mapOf("mood" to VariableWrite.Set("calm"))))
      library.chats.faults.failing = ChatWritePoint.DeleteMessagesRemoved

      assertEquals(ChatDeleteResult.Failed, library.chats.repository.delete(chat.id))

      assertEquals(listOf(harbor.id), library.attachedIds(AttachTarget.Chat(chat.id)))
      assertEquals(listOf(sticky(harbor)), library.timedStates.of(chat.id))
      assertEquals(mapOf("mood" to "calm"), library.variables.chat(chat.id))
    }
  }

  @Test
  fun deletingAPersonaRemovesItsAttachmentsAndKeepsItsLorebooks() = runTest {
    LorebookLibrary(directory).use { library ->
      library.chats.shippedDefaultsWritten()
      val persona = library.chats.personas.created(wren())
      val harbor = library.created()
      library.repository.attach(harbor.id, AttachTarget.Persona(persona.id))

      assertEquals(DefaultedDeleteResult.Deleted, library.chats.personas.repository.delete(persona.id))

      assertEquals(harbor, library.stored(harbor.id))
      assertEquals(emptyList(), library.repository.attachedTo(AttachTarget.Persona(persona.id)).first())
      assertEquals(listOf(RowKey.JoinRow(harbor.id, persona.id)), library.tombstoneKeys(LorebookAttachmentsEntityType))
    }
  }

  private fun sticky(lorebook: Lorebook) =
    LorebookTimedState(lorebook.entries.first().id, TimedEffect.Sticky, start = 1, end = 3, protected = false)
}
