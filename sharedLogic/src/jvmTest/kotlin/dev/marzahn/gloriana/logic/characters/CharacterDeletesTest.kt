package dev.marzahn.gloriana.logic.characters

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.generation.ReplyHarness
import dev.marzahn.gloriana.logic.generation.ReplyStartResult
import dev.marzahn.gloriana.logic.storage.ChatsWithCharacter
import dev.marzahn.gloriana.logic.summary.MessageRange
import dev.marzahn.gloriana.logic.summary.SnippetSaveResult
import dev.marzahn.gloriana.logic.summary.saveLayer0ForTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

class CharacterDeletesTest {
  @TempDir
  lateinit var directory: Path

  private val harness by lazy { ReplyHarness(directory) }
  private val deletes by lazy { harness.characterDeletes() }

  @AfterEach
  fun close() = harness.close()

  private val Chat.characterId: Uuid get() = characterIds.single()

  private suspend fun stored(chat: Chat) = harness.library.repository.chat(chat.id).first()

  @Test
  fun aRunningReplyIsStoppedAndItsChatDeletedWithTheCharacter() = runBlocking {
    val chat = harness.chat()
    assertIs<SnippetSaveResult.Saved>(
      harness.snippets.saveLayer0ForTest(chat.id, "Opening.", MessageRange(0, 0)),
    )
    harness.gate.close(textsLetThrough = 1)
    harness.sent(chat.id)
    harness.arrivedSome(chat.id)
    assertTrue(chat.id in harness.writer.summaryLeftOut.first())

    val result = withTimeout(10.seconds) { deletes.delete(chat.characterId, ChatsOfDeletedCharacter.Delete) }

    assertEquals(DeleteResult.Deleted, result)
    assertNull(stored(chat))
    assertFalse(chat.id in harness.writer.replies.first())
    assertFalse(chat.id in harness.writer.summaryLeftOut.first())
  }

  @Test
  fun aKeptChatHasItsStoppedReplyKept() = runBlocking {
    val chat = harness.chat()
    harness.gate.close(textsLetThrough = 1)
    val messageId = harness.sent(chat.id)
    harness.arrivedSome(chat.id)

    val result = withTimeout(10.seconds) { deletes.delete(chat.characterId, ChatsOfDeletedCharacter.Keep) }

    assertEquals(DeleteResult.Deleted, result)
    assertEquals(messageId, harness.library.messages(chat.id).last().id)
  }

  @Test
  fun noReplyStartsInAChatWhileItsCharacterIsDeleted() = runBlocking {
    val chat = harness.chat()
    val refusedMidDelete = mutableListOf<ReplyStartResult>()
    harness.library.faults.onReaching[CharacterWritePoint.DeleteChildrenRemoved] = {
      refusedMidDelete += runBlocking { harness.writer.send(chat.id, "Still there?") }
    }

    assertEquals(DeleteResult.Deleted, deletes.delete(chat.characterId, ChatsOfDeletedCharacter.Keep))

    assertEquals(listOf<ReplyStartResult>(ReplyStartResult.ReplyRunning), refusedMidDelete)
    assertEquals(ReplyStartResult.CharacterGone, harness.writer.send(chat.id, "Still there?"))
  }

  @Test
  fun aChatStartedAfterTheChatsWereClaimedIsKeptWithoutTheCharacter() = runBlocking {
    val chat = harness.chat()
    val library = harness.library
    val character = library.characters.character(chat.characterId)
    val late = CompletableDeferred<Chat>()
    val startingOneMore = object : ChatsWithCharacter by library.characters.chats {
      override suspend fun ids(characterId: Uuid): Set<Uuid> =
        library.characters.chats.ids(characterId).also { late.complete(library.started(library.newChat(character))) }
    }

    val result = harness.characterDeletes(startingOneMore).delete(chat.characterId, ChatsOfDeletedCharacter.Delete)

    assertEquals(DeleteResult.Deleted, result)
    assertNull(stored(chat))
    assertEquals(emptyList(), stored(late.await())?.characterIds)
  }

  @Test
  fun chatsThatCannotBeListedFailTheDeleteAndKeepTheCharacter() = runBlocking {
    val chat = harness.chat()
    val unreadable = object : ChatsWithCharacter by harness.library.characters.chats {
      override suspend fun ids(characterId: Uuid): Set<Uuid> = throw IOException("disk gone")
    }

    val result = harness.characterDeletes(unreadable).delete(chat.characterId, ChatsOfDeletedCharacter.Delete)

    assertEquals(DeleteResult.Failed, result)
    assertEquals(chat.characterId, harness.library.characters.character(chat.characterId).id)
    assertEquals(chat.id, stored(chat)?.id)
  }
}
