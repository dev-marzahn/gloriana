package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.chat.fork.ChatFork
import dev.marzahn.gloriana.logic.chat.fork.ForkResult
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.fork_done
import dev.marzahn.gloriana.ui.resources.fork_done_without_reply
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

internal class MessageChanges(
  private val shown: ShownChat,
  private val saves: MessageSaves,
  private val chatFork: ChatFork,
) {
  private val drawOverrides = MessageDrawOverrides(shown, ::write)
  private val forkedChats = Channel<Uuid>(Channel.BUFFERED)

  val forked: Flow<Uuid> = forkedChats.receiveAsFlow()

  fun write(chatId: Uuid, write: MessageWrite.Stored, onComplete: (Boolean) -> Unit = {}) {
    shown.scope.launch {
      val result = saves.save(chatId, write)
      if (result.failed) shown.noteNotDone(write, result.storageFull)
      onComplete(result == MessageActionResult.Done)
    }
  }

  fun draw(page: ChatPage, intent: MessageIntent.Drawing) = drawOverrides.on(page, intent)

  fun onDisplay(page: ChatPage, intent: ChatIntent.Display) {
    val chatId = page.chat.id
    when (intent) {
      is ChatIntent.SetChatTierOverride -> write(chatId, MessageWrite.ChatTierOverride(intent.tier))
      is ChatIntent.SetChatScriptsAllowed -> write(chatId, MessageWrite.ChatScriptsAllowed(intent.allowed))
      is ChatIntent.RunChatScripts ->
        write(chatId, MessageWrite.ChatScriptsAllowed(allowed = true), intent.onComplete)
      is ChatIntent.SetBlockOpen -> shown.scope.launch {
        intent.onSaved(saves.setBlockOpen(chatId, intent.kind, intent.open))
      }
    }
  }

  fun fork(page: ChatPage, messageId: Uuid) {
    if (!page.canGoOn || shown.work.value.forking) return
    shown.work.update { it.copy(forking = true) }
    shown.scope.launch {
      val title = page.chat.title
      val forkedTitle = forkTitle(title)
      val result = chatFork.fork(page.chat.id, messageId) { forkedTitle }
      shown.work.update { it.copy(forking = false) }
      when (result) {
        is ForkResult.Forked -> {
          val done = if (result.leftOutGenerating) Res.string.fork_done_without_reply else Res.string.fork_done
          shown.say(getString(done, title))
          forkedChats.send(result.chatId)
        }
        ForkResult.StorageFull -> shown.noteNotDone(MessageWrite.Fork(messageId), storageFull = true)
        ForkResult.Failed -> shown.noteNotDone(MessageWrite.Fork(messageId), storageFull = false)
        ForkResult.ChatGone, ForkResult.CharacterGone, ForkResult.MessageGone -> Unit
      }
    }
  }

  fun askToDelete(page: ChatPage, ids: Set<Uuid>) {
    val messages = page.messages.filter { it.id in ids }
    if (messages.isEmpty()) return
    shown.ask.value = ChatAsk.DeleteMessages(
      ids = messages.map { it.id }.toSet(),
      swipes = messages.sumOf { it.storedSwipes },
      takesWriting = messages.any { it.beingWritten },
      fromSelection = shown.work.value.selection != null,
    )
  }

  fun confirmDelete(chatId: Uuid) {
    val ask = shown.ask.value as? ChatAsk.DeleteMessages ?: return
    if (ask.busy) return
    shown.ask.value = ask.copy(busy = true)
    if (ask.fromSelection) shown.work.update { it.copy(selection = null) }
    write(chatId, MessageWrite.Delete(ask.ids)) {
      shown.ask.update { open -> open.takeUnless { it is ChatAsk.DeleteMessages } }
    }
  }
}
