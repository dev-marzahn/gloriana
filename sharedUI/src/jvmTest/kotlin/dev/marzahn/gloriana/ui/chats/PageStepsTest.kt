package dev.marzahn.gloriana.ui.chats

import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class PageStepsTest {
  private val shown = ChatPageState.Shown(testChatPage(connectionId = null))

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
