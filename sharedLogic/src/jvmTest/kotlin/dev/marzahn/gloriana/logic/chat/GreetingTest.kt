package dev.marzahn.gloriana.logic.chat

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class GreetingTest {
  @TempDir
  lateinit var directory: Path

  private fun message(position: Long, role: MessageRole) = ChatMessage(
    id = Uuid.random(),
    position = position,
    role = role,
    speakingCharacterId = null,
    hidden = false,
    shown = Swipe(Uuid.random(), 0, "text", "", SwipeEnd.Complete),
    swipeCount = 1,
    failedNewSwipe = null,
  )

  @Test
  fun theCharactersMessageAtTheChatsStartIsTheGreeting() {
    assertTrue(message(GREETING_POSITION, MessageRole.Character).isGreeting)
  }

  @Test
  fun aReplyFirstInTheHistoryIsNoGreeting() {
    val history = listOf(message(1, MessageRole.Character), message(2, MessageRole.User))

    assertFalse(history.any { it.isGreeting })
  }

  @Test
  fun theUsersFirstMessageIsNoGreeting() {
    assertFalse(message(GREETING_POSITION, MessageRole.User).isGreeting)
  }

  @Test
  fun aChatStartedWithAGreetingHoldsItAtTheGreetingsPosition() = runTest {
    ChatLibrary(directory).use { library ->
      val chat = library.started(library.newChat(library.character()))

      val greeting = library.messages(chat.id).single()

      assertEquals(GREETING_POSITION, greeting.position)
      assertTrue(greeting.isGreeting)
    }
  }
}
