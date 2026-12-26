package dev.marzahn.gloriana.logic.chat.fork

import dev.marzahn.gloriana.logic.characters.ChatsOfDeletedCharacter
import dev.marzahn.gloriana.logic.chat.ChatChangeResult
import dev.marzahn.gloriana.logic.chat.ChatLibrary
import dev.marzahn.gloriana.logic.chat.ChatSettingChange
import dev.marzahn.gloriana.logic.chat.ChatWritePoint
import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.chat.MessageRole
import dev.marzahn.gloriana.logic.chat.SwipeState
import dev.marzahn.gloriana.logic.chat.refuseInsertsInto
import dev.marzahn.gloriana.logic.chat.storage.ChatSummaryMessages
import dev.marzahn.gloriana.logic.chat.storage.MessageEntity
import dev.marzahn.gloriana.logic.chat.storage.SwipeEntity
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.LorebookLibrary
import dev.marzahn.gloriana.logic.lorebook.LorebookTimedState
import dev.marzahn.gloriana.logic.lorebook.TimedEffect
import dev.marzahn.gloriana.logic.lorebook.TimedStateReplaceResult
import dev.marzahn.gloriana.logic.lorebook.lorebook
import dev.marzahn.gloriana.logic.personas.wren
import dev.marzahn.gloriana.logic.prompt.AssemblyWrites
import dev.marzahn.gloriana.logic.settings.LibrarySettings
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.UuidV7IdFactory
import dev.marzahn.gloriana.logic.summary.MessageRange
import dev.marzahn.gloriana.logic.summary.Snippet
import dev.marzahn.gloriana.logic.summary.SnippetRepository
import dev.marzahn.gloriana.logic.summary.SnippetSaveResult
import dev.marzahn.gloriana.logic.summary.SnippetWriteResult
import dev.marzahn.gloriana.logic.summary.SummarySettingsStore
import dev.marzahn.gloriana.logic.summary.windowTokenCounter
import dev.marzahn.gloriana.logic.summary.saveLayer0ForTest
import dev.marzahn.gloriana.logic.summary.savePromotionForTest
import dev.marzahn.gloriana.logic.summary.storage.SNIPPETS_TABLE
import dev.marzahn.gloriana.logic.summary.storage.SnippetWrites
import dev.marzahn.gloriana.logic.variables.VariableWrite
import dev.marzahn.gloriana.logic.variables.VariableWriteResult
import dev.marzahn.gloriana.logic.variables.VariableWrites
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class ChatForkTest {
  @TempDir
  lateinit var directory: Path

  @Test
  fun forkInsideWindowCopiesMessagesSnippetsSettingsAndSkipsContextLogs() = runTest {
    ChatLibrary(directory).use { library ->
      val snippets = library.snippets()
      val lorebooks = LorebookLibrary(library)
      val character = library.character()
      val chat = library.started(library.newChat(character))
      val attachedLorebook = lorebooks.created(lorebook("World"))
      lorebooks.repository.attach(attachedLorebook.id, AttachTarget.Chat(chat.id))

      val messages = listOf(library.messages(chat.id).single().id) + (1L..5L).map { position ->
        library.addMessage(chat.id, position, roleAt(position), "Message $position")
      }
      val l0 = snippets.savedLayer0(chat.id, "Summary 0..2", MessageRange(0, 2))
      assertEquals(SnippetWriteResult.Saved, snippets.updateText(l0.id, "Edited 0..2"))
      assertEquals(SnippetWriteResult.Saved, snippets.markStale(l0.id))

      val forked = assertIs<ForkResult.Forked>(
        library.fork.fork(chat.id, messages[4]) { "$it (fork)" },
      )
      assertFalse(forked.leftOutGenerating)
      assertNotEquals(chat.id, forked.chatId)

      val forkedChat = library.stored(forked.chatId)
      assertEquals("${chat.title} (fork)", forkedChat.title)
      assertEquals(chat.characterIds, forkedChat.characterIds)
      assertEquals(chat.personaId, forkedChat.personaId)
      assertEquals(chat.presetId, forkedChat.presetId)
      assertEquals(chat.connectionId, forkedChat.connectionId)
      assertEquals(listOf(attachedLorebook.id), lorebooks.attachedIds(AttachTarget.Chat(forked.chatId)))

      val forkedMessages = library.messages(forked.chatId)
      assertEquals(listOf(0L, 1L, 2L, 3L, 4L), forkedMessages.map { it.position })
      assertTrue(forkedMessages.map { it.id }.none { it in messages })

      val forkedSnippets = snippets.summary(forked.chatId)
      assertEquals(1, forkedSnippets.size)
      assertNotEquals(l0.id, forkedSnippets.single().id)
      assertEquals("Edited 0..2", forkedSnippets.single().text)
      assertTrue(forkedSnippets.single().edited)
      assertTrue(forkedSnippets.single().stale)
      assertEquals(MessageRange(0, 2), forkedSnippets.single().messageRange)

      val window = snippets.observeVerbatimWindow(forked.chatId).first()
      assertEquals(2L, window.lastCoveredPosition)
      assertEquals(listOf(3L, 4L), window.messages.map { it.position })

      assertEquals(emptyList(), library.contextLogs.logs(forked.chatId).first())
    }
  }

  @Test
  fun forkInsideLayer0SnippetBringsItsMessagesBackVerbatim() = runTest {
    ChatLibrary(directory).use { library ->
      val snippets = library.snippets()
      val chat = library.started(library.newChat(library.character()))
      val messages = listOf(library.messages(chat.id).single().id) + (1L..7L).map { position ->
        library.addMessage(chat.id, position, roleAt(position), "Message $position")
      }
      val s0 = snippets.savedLayer0(chat.id, "S0", MessageRange(0, 2))
      snippets.savedLayer0(chat.id, "S1", MessageRange(3, 5))

      val midFork = assertIs<ForkResult.Forked>(library.fork.fork(chat.id, messages[4], ::forkTitle))
      assertEquals(listOf(0L, 1L, 2L, 3L, 4L), library.messages(midFork.chatId).map { it.position })
      val midSummary = snippets.summary(midFork.chatId)
      assertEquals(listOf("S0"), midSummary.map { it.text })
      assertNotEquals(s0.id, midSummary.single().id)
      val midWindow = snippets.observeVerbatimWindow(midFork.chatId).first()
      assertEquals(2L, midWindow.lastCoveredPosition)
      assertEquals(listOf(3L, 4L), midWindow.messages.map { it.position })

      val boundaryFork = assertIs<ForkResult.Forked>(library.fork.fork(chat.id, messages[2], ::forkTitle))
      assertEquals(listOf(0L, 1L, 2L), library.messages(boundaryFork.chatId).map { it.position })
      assertEquals(listOf("S0"), snippets.summary(boundaryFork.chatId).map { it.text })
      val boundaryWindow = snippets.observeVerbatimWindow(boundaryFork.chatId).first()
      assertEquals(2L, boundaryWindow.lastCoveredPosition)
      assertEquals(emptyList(), boundaryWindow.messages)
    }
  }

  @Test
  fun forkInsidePromotedSnippetReplacesCutSnippetsDownToLayer0() = runTest {
    ChatLibrary(directory).use { library ->
      val snippets = library.snippets()
      val chat = library.started(library.newChat(library.character()))
      val messages = listOf(library.messages(chat.id).single().id) + (1L..16L).map { position ->
        library.addMessage(chat.id, position, roleAt(position), "Message $position")
      }

      val l0a = snippets.savedLayer0(chat.id, "L0 A", MessageRange(0, 2))
      val l0b = snippets.savedLayer0(chat.id, "L0 B", MessageRange(3, 5))
      val l0c = snippets.savedLayer0(chat.id, "L0 C", MessageRange(6, 8))
      val l0d = snippets.savedLayer0(chat.id, "L0 D", MessageRange(9, 11))
      snippets.savedLayer0(chat.id, "L0 E", MessageRange(12, 14))

      val l1a = snippets.savedPromotion(chat.id, layer = 1, sourceIds = listOf(l0a.id, l0b.id), text = "L1 A")
      val l1b = snippets.savedPromotion(chat.id, layer = 1, sourceIds = listOf(l0c.id, l0d.id), text = "L1 B")
      snippets.savedPromotion(chat.id, layer = 2, sourceIds = listOf(l1a.id, l1b.id), text = "L2 Root")

      val forked = assertIs<ForkResult.Forked>(library.fork.fork(chat.id, messages[10], ::forkTitle))

      assertEquals((0L..10L).toList(), library.messages(forked.chatId).map { it.position })

      val forkedSummary = snippets.summary(forked.chatId)
      assertEquals(listOf("L1 A", "L0 C"), forkedSummary.map { it.text })
      assertEquals(listOf(1, 0), forkedSummary.map { it.layer })
      assertNull(forkedSummary[0].coveredBy)
      assertNull(forkedSummary[1].coveredBy)

      val forkedL1aSources = snippets.sourcesOf(forkedSummary[0].id)
      assertEquals(listOf("L0 A", "L0 B"), forkedL1aSources.map { it.text })
      assertTrue(forkedL1aSources.all { it.coveredBy == forkedSummary[0].id })
      assertTrue(forkedL1aSources.map { it.id }.none { it in setOf(l0a.id, l0b.id) })

      val forkedWindow = snippets.observeVerbatimWindow(forked.chatId).first()
      assertEquals(8L, forkedWindow.lastCoveredPosition)
      assertEquals(listOf(9L, 10L), forkedWindow.messages.map { it.position })

      assertEquals(listOf("L2 Root", "L0 E"), snippets.summary(chat.id).map { it.text })
      assertEquals(listOf(15L, 16L), snippets.observeVerbatimWindow(chat.id).first().messages.map { it.position })
    }
  }

  @Test
  fun forkCopiesEverySwipeAndClearsFailedLogReference() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character()))
      val messageId = UuidV7IdFactory.newId()
      val failedLogId = UuidV7IdFactory.newId()
      library.database.chatDao().insert(
        MessageEntity(
          id = messageId,
          chatId = chat.id,
          position = 1L,
          role = MessageRole.Character,
          speakingCharacterId = chat.characterIds.single(),
          hidden = true,
          shownSwipe = 1,
          updatedAt = 2_000,
        ),
      )
      library.database.chatDao().insertSwipes(
        listOf(
          SwipeEntity(UuidV7IdFactory.newId(), messageId, 0, "First", "Reason 0", SwipeState.Complete, 2_000, null),
          SwipeEntity(UuidV7IdFactory.newId(), messageId, 1, "Second", "Reason 1", SwipeState.Unfinished, 2_001, null),
          SwipeEntity(
            UuidV7IdFactory.newId(),
            messageId,
            2,
            "",
            "",
            SwipeState.Failed,
            2_002,
            failedLogId = failedLogId,
            superseded = false,
          ),
        ),
      )

      val forked = assertIs<ForkResult.Forked>(library.fork.fork(chat.id, messageId, ::forkTitle))
      val copied = library.database.chatDao().messagesWithSwipes(forked.chatId).last()
      assertNotEquals(messageId, copied.message.id)
      assertTrue(copied.message.hidden)
      assertEquals(1, copied.message.shownSwipe)

      val copiedSwipes = copied.swipes.sortedBy { it.swipeIndex }
      assertEquals(listOf("First", "Second", ""), copiedSwipes.map { it.text })
      assertEquals(listOf("Reason 0", "Reason 1", ""), copiedSwipes.map { it.reasoning })
      assertEquals(listOf(SwipeState.Complete, SwipeState.Unfinished, SwipeState.Failed), copiedSwipes.map { it.state })
      assertTrue(copiedSwipes.all { it.failedLogId == null })

      assertEquals(MessageActionResult.Done, library.messageActions.showSwipe(copied.message.id, 0))
      assertEquals("First", library.messages(forked.chatId).last().shown.text)
      assertEquals("Second", library.messages(chat.id).last().shown.text)
    }
  }

  @Test
  fun editsInEitherChatDoNotAffectTheOther() = runTest {
    ChatLibrary(directory).use { library ->
      val snippets = library.snippets()
      val lorebooks = LorebookLibrary(library)
      val chat = library.started(library.newChat(library.character()))
      val attachedLorebook = lorebooks.created(lorebook("Realm"))
      lorebooks.repository.attach(attachedLorebook.id, AttachTarget.Chat(chat.id))
      val m1 = library.addMessage(chat.id, 1L, MessageRole.User, "Original user")
      val m2 = library.addMessage(chat.id, 2L, MessageRole.Character, "Original reply")
      val originalSnippet = snippets.savedLayer0(chat.id, "Original snippet", MessageRange(0, 1))

      val secondPersona = library.personas.created(wren()).id

      val forked = assertIs<ForkResult.Forked>(library.fork.fork(chat.id, m2, ::forkTitle))
      val forkedMessages = library.messages(forked.chatId)
      val forkedSnippet = snippets.summary(forked.chatId).single()

      assertEquals(MessageActionResult.Done, library.messageActions.editMessage(forkedMessages[2].id, "Forked reply"))
      assertEquals(
        ChatChangeResult.Changed,
        library.repository.change(forked.chatId, ChatSettingChange.Persona(secondPersona)),
      )
      assertEquals(SnippetWriteResult.Saved, snippets.updateText(forkedSnippet.id, "Forked snippet"))
      lorebooks.repository.detach(attachedLorebook.id, AttachTarget.Chat(forked.chatId))

      assertEquals("Original reply", library.messages(chat.id)[2].shown.text)
      assertEquals(chat.personaId, library.stored(chat.id).personaId)
      assertEquals("Original snippet", snippets.summary(chat.id).single().text)
      assertEquals(listOf(attachedLorebook.id), lorebooks.attachedIds(AttachTarget.Chat(chat.id)))

      assertEquals(MessageActionResult.Done, library.messageActions.editMessage(m1, "Edited in original"))
      assertEquals(SnippetWriteResult.Saved, snippets.updateText(originalSnippet.id, "Edited original snippet"))

      assertEquals("Original user", library.messages(forked.chatId)[1].shown.text)
      assertEquals("Forked snippet", snippets.summary(forked.chatId).single().text)
    }
  }

  @Test
  fun forkLeavesOutMessageStillGenerating() = runTest {
    ChatLibrary(directory).use { library ->
      val character = library.character()
      val chat = library.started(library.newChat(character))
      val greetingId = library.messages(chat.id).single().id
      val draft = checkNotNull(
        library.replyRows.startReply(chat.id, "Hello there", character.id, AssemblyWrites.None, emptyList()),
      )

      val forkedFromDraft = assertIs<ForkResult.Forked>(library.fork.fork(chat.id, draft.messageId, ::forkTitle))
      assertTrue(forkedFromDraft.leftOutGenerating)

      val forkedMessages = library.messages(forkedFromDraft.chatId)
      assertEquals(listOf(0L, 1L), forkedMessages.map { it.position })
      assertEquals("Hello there", forkedMessages.last().shown.text)
      assertEquals(emptyList(), library.database.swipeDraftDao().messageIdsOfChat(forkedFromDraft.chatId))
      assertEquals(listOf(draft.messageId), library.database.swipeDraftDao().messageIdsOfChat(chat.id))

      val forkedFromEarlier = assertIs<ForkResult.Forked>(library.fork.fork(chat.id, greetingId, ::forkTitle))
      assertFalse(forkedFromEarlier.leftOutGenerating)
      assertEquals(listOf(0L), library.messages(forkedFromEarlier.chatId).map { it.position })
    }
  }

  @Test
  fun forkDoesNotCopyChatVariablesOrLorebookTimedState() = runTest {
    ChatLibrary(directory).use { library ->
      val lorebooks = LorebookLibrary(library)
      val chat = library.started(library.newChat(library.character()))
      val greetingId = library.messages(chat.id).single().id
      val attachedLorebook = lorebooks.created(lorebook("Realm"))
      val entryId = attachedLorebook.entries.first().id

      assertEquals(
        VariableWriteResult.Written,
        library.variables.write(chat.id, VariableWrites(chat = mapOf("gold" to VariableWrite.Set("42")))),
      )
      assertEquals(
        TimedStateReplaceResult.Replaced,
        lorebooks.timedStates.replace(
          chat.id,
          listOf(LorebookTimedState(entryId, TimedEffect.Sticky, start = 0, end = 3, protected = false)),
        ),
      )

      val forked = assertIs<ForkResult.Forked>(library.fork.fork(chat.id, greetingId, ::forkTitle))

      assertEquals(emptyMap(), library.variables.chat(forked.chatId))
      assertEquals(emptyList(), lorebooks.timedStates.of(forked.chatId))
      assertEquals(mapOf("gold" to "42"), library.variables.chat(chat.id))
      assertEquals(1, lorebooks.timedStates.of(chat.id).size)
    }
  }

  @Test
  fun forkRejectsMissingChatCharacterOrMessageAndRollsBackOnFailure() = runTest {
    ChatLibrary(directory).use { library ->
      val character = library.character()
      val chat = library.started(library.newChat(character))
      val greetingId = library.messages(chat.id).single().id
      val snippets = library.snippets()
      snippets.savedLayer0(chat.id, "S0", MessageRange(0, 0))

      assertEquals(ForkResult.ChatGone, library.fork.fork(UuidV7IdFactory.newId(), greetingId, ::forkTitle))
      assertEquals(ForkResult.MessageGone, library.fork.fork(chat.id, UuidV7IdFactory.newId(), ::forkTitle))

      library.faults.failing = ChatWritePoint.ForkMessagesWritten
      assertEquals(ForkResult.Failed, library.fork.fork(chat.id, greetingId, ::forkTitle))
      assertEquals(listOf(chat.id), library.repository.chats().first().map { it.id })
      library.faults.failing = null

      library.characters.deletes.delete(character.id, ChatsOfDeletedCharacter.Keep)
      assertEquals(ForkResult.CharacterGone, library.fork.fork(chat.id, greetingId, ::forkTitle))
    }
  }

  @Test
  fun aForkThatFailsWhileCopyingTheSummaryLeavesNoNewChat() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character()))
      library.snippets().savedLayer0(chat.id, "S0", MessageRange(0, 0))
      library.database.refuseInsertsInto(SNIPPETS_TABLE)

      val forked = library.fork.fork(chat.id, library.messages(chat.id).single().id, ::forkTitle)

      assertEquals(ForkResult.Failed, forked)
      assertEquals(listOf(chat.id), library.repository.chats().first().map { it.id })
    }
  }
}

private fun forkTitle(title: String): String = "$title (fork)"

private fun roleAt(position: Long): MessageRole = if (position % 2L == 1L) MessageRole.User else MessageRole.Character

private fun ChatLibrary.snippets(): SnippetRepository {
  val updatedAt = UpdatedAtClock(clock)
  val settings = SummarySettingsStore(database, LibrarySettings(database, updatedAt), connections.lookup)
  return SnippetRepository(
    database,
    database.snippetDao(),
    SnippetWrites(database, database.snippetDao(), UuidV7IdFactory, updatedAt, ChatSummaryMessages(database.chatDao())),
    repository,
    settings,
    windowTokenCounter(),
  )
}

private suspend fun SnippetRepository.savedLayer0(chatId: Uuid, text: String, range: MessageRange): Snippet =
  assertIs<SnippetSaveResult.Saved>(saveLayer0ForTest(chatId, text, range)).snippet

private suspend fun SnippetRepository.savedPromotion(
  chatId: Uuid,
  layer: Int,
  sourceIds: List<Uuid>,
  text: String,
): Snippet = assertIs<SnippetSaveResult.Saved>(savePromotionForTest(chatId, layer, sourceIds, text)).snippet

private suspend fun ChatLibrary.addMessage(
  chatId: Uuid,
  position: Long,
  role: MessageRole,
  text: String,
): Uuid {
  val messageId = UuidV7IdFactory.newId()
  val now = clock.now().toEpochMilliseconds()
  database.chatDao().insert(
    MessageEntity(
      id = messageId,
      chatId = chatId,
      position = position,
      role = role,
      speakingCharacterId = null,
      hidden = false,
      shownSwipe = 0,
      updatedAt = now,
    ),
  )
  database.chatDao().insert(
    SwipeEntity(
      id = UuidV7IdFactory.newId(),
      messageId = messageId,
      swipeIndex = 0,
      text = text,
      reasoning = "",
      state = SwipeState.Complete,
      updatedAt = now,
      failedLogId = null,
    ),
  )
  return messageId
}
