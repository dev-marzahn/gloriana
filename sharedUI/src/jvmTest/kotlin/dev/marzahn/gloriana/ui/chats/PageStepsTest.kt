package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid

class PageStepsTest {
  private val characterId = Uuid.random()
  private val shown = ChatPageState.Shown(
    ChatPage(
      chat = Chat(Uuid.random(), "Ada", listOf(characterId), Uuid.random(), Uuid.random(), null),
      speaker = ChatSpeaker.Of(characterId, "Ada", avatarPath = null),
      connection = null,
      messages = emptyList(),
      choices = ChoiceLists(emptyList(), emptyList(), emptyList()),
      writing = false,
      backgroundRefused = false,
      logs = KeptLogs.Known(emptySet()),
      impersonation = null,
      lorebooks = ChatLorebooks.None,
      summary = ChatSummaryUi.Empty,
    ),
  )

  private suspend fun wentAway(vararg states: ChatPageState) = flowOf(*states).steps().toList().map { it.wentAway }

  @Test
  fun aChatThatWasShownAndThenIsGoneWentAwayOnce() = runTest {
    assertEquals(
      listOf(false, false, true, false),
      wentAway(ChatPageState.Loading(), shown, ChatPageState.Gone, ChatPageState.Gone),
    )
  }

  @Test
  fun aChatAlreadyGoneWhenItFirstLoadsWentAway() = runTest {
    assertEquals(listOf(false, true), wentAway(ChatPageState.Loading(), ChatPageState.Gone))
  }

  @Test
  fun eachStepCarriesTheStateItShows() = runTest {
    val shownStates = flowOf(ChatPageState.Loading(), shown).steps().toList().map(PageStep::now)

    assertEquals(listOf(ChatPageState.Loading(), shown), shownStates)
  }
}
