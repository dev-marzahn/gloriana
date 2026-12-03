package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.assets.AssetFiles
import dev.marzahn.gloriana.logic.characters.CharacterRepository
import dev.marzahn.gloriana.logic.characters.StoredCharacter
import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.chat.ChatMessage
import dev.marzahn.gloriana.logic.chat.ChatRepository
import dev.marzahn.gloriana.logic.connection.Connection
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.contextlog.ContextLogSummary
import dev.marzahn.gloriana.logic.contextlog.ContextLogs
import dev.marzahn.gloriana.logic.generation.ImpersonationWriter
import dev.marzahn.gloriana.logic.generation.LiveImpersonation
import dev.marzahn.gloriana.logic.generation.LiveReply
import dev.marzahn.gloriana.logic.generation.ReplyKind
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.tasks.ProcessHold
import dev.marzahn.gloriana.logic.tasks.TaskRunner
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebookSource
import dev.marzahn.gloriana.ui.lorebooks.attach.ChatLorebooks
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.scan
import kotlin.uuid.Uuid

@OptIn(ExperimentalCoroutinesApi::class)
class ChatPageSource(
  private val chats: ChatRepository,
  private val characters: CharacterRepository,
  private val replies: ReplyWriter,
  private val impersonations: ImpersonationWriter,
  private val connections: ConnectionRepository,
  private val choices: ChatChoices,
  private val runner: TaskRunner,
  private val assets: AssetFiles,
  private val contextLogs: ContextLogs,
  private val lorebooks: ChatLorebookSource,
) {
  fun of(id: Uuid): Flow<ChatPageState> = chats.chat(id)
    .flatMapLatest { chat -> if (chat == null) flowOf(ChatPageState.Gone) else shownOf(chat) }
    .onStart { emit(ChatPageState.Loading) }
    .catch { emit(ChatPageState.CouldNotLoad) }

  private fun shownOf(chat: Chat): Flow<ChatPageState> {
    val live = combine(replies.replies, impersonations.impersonations) { replies, impersonations ->
      replies[chat.id] to impersonations[chat.id]
    }
    val messages = combine(chats.messages(chat.id), live, ::Pair)
      .scan(null as MessagesNow?) { before, (stored, liveNow) ->
        val (reply, impersonation) = liveNow
        val failure = swipeFailureSeen(before?.swipeFailure, stored, reply)
        MessagesNow(shownMessages(stored, reply, failure?.shownIndex), reply, impersonation, failure)
      }
      .filterNotNull()
    val around = combine(choices.lists, keptLogsOf(chat.id), lorebooks.of(chat), ::AroundTheChat)
    return combine(speakerOf(chat), connectionOf(chat.connectionId), messages, around, runner.processHold) {
        speaker, connection, (shown, reply, impersonation), around, hold ->
      val writing = reply is LiveReply.Writing
      val refused = (writing || impersonation is LiveImpersonation.Writing) && hold == ProcessHold.Refused
      ChatPageState.Shown(
        ChatPage(
          chat,
          speaker,
          connection,
          shown,
          around.lists,
          writing,
          refused,
          around.logs,
          impersonation,
          around.lorebooks,
        ),
      )
    }
  }

  private fun keptLogsOf(chatId: Uuid): Flow<KeptLogs> =
    contextLogs.logs(chatId).map<List<ContextLogSummary>, KeptLogs> { logs -> KeptLogs.Known(logs.ids()) }
      .catch { emit(KeptLogs.Unknown) }

  private fun speakerOf(chat: Chat): Flow<ChatSpeaker> {
    val id = chat.characterIds.firstOrNull() ?: return flowOf(ChatSpeaker.Deleted)
    return characters.storedCharacter(id).map { stored ->
      when (stored) {
        null -> ChatSpeaker.Deleted
        is StoredCharacter.Unreadable -> ChatSpeaker.Of(id, stored.name, avatarPath = null)
        is StoredCharacter.Readable -> stored.character.let {
          ChatSpeaker.Of(it.id, it.fields.name, it.avatar?.let(assets::pathOf))
        }
      }
    }
  }

  private fun connectionOf(id: Uuid?): Flow<Connection?> = id?.let(connections::connection) ?: flowOf(null)
}

private class AroundTheChat(val lists: ChoiceLists, val logs: KeptLogs, val lorebooks: ChatLorebooks)

private fun List<ContextLogSummary>.ids(): Set<Uuid> = mapTo(mutableSetOf()) { it.id }

private class SwipeFailure(val reply: LiveReply.Failed, val shownIndex: Int?)

private data class MessagesNow(
  val shown: List<ShownMessage>,
  val reply: LiveReply?,
  val impersonation: LiveImpersonation?,
  val swipeFailure: SwipeFailure?,
)

private fun swipeFailureSeen(before: SwipeFailure?, stored: List<ChatMessage>, reply: LiveReply?): SwipeFailure? =
  when {
    reply !is LiveReply.Failed || reply.kind != ReplyKind.Swipe -> null
    before?.reply == reply -> before
    else -> SwipeFailure(reply, stored.find { it.id == reply.messageId }?.shown?.index)
  }
