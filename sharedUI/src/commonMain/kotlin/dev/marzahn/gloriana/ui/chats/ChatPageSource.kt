package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
internal class ChatPageSource(
  private val chats: ChatRepository,
  private val speakers: ChatSpeakers,
  private val messages: ShownMessagesSource,
  private val choices: ChatChoices,
  private val summary: ChatSummaryStatus,
  private val display: ChatDisplaySource,
) {
  fun of(id: Uuid): Flow<ChatPageState> = chats.chat(id)
    .flatMapLatest { chat -> if (chat == null) flowOf(ChatPageState.Gone) else shownOf(chat) }

  private fun shownOf(chat: Chat): Flow<ChatPageState> = combine(
    speakers.of(chat),
    messages.of(chat.id),
    choices.of(chat),
    summary.of(chat),
    display.of(chat.id),
  ) { speaker, messagesNow, choicesNow, summaryNow, displayNow ->
    ChatPageState.Shown(
      ChatPage(
        chat = chat,
        speaker = speaker,
        connection = choicesNow.connection,
        messages = messagesNow.shown,
        choices = choicesNow.lists,
        writing = messagesNow.writing,
        processHold = messagesNow.processHold,
        logs = messagesNow.logs,
        impersonation = messagesNow.impersonation,
        lorebooks = choicesNow.lorebooks,
        summary = summaryNow,
        display = displayNow,
        improvement = messagesNow.improvement,
      ),
    )
  }
}
