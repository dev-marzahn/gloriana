package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.message_copied
import dev.marzahn.gloriana.ui.resources.messages_copied
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

internal class MessageWork(
  private val shown: ShownChat,
  val edits: MessageEditing,
  private val recalls: MessageRecalls,
  private val writing: ComposerWriting,
  val changes: MessageChanges,
  private val sender: ChatSender,
) {
  private val selecting = MessageSelecting(shown.work)

  val ui: Flow<MessageWorkUi> = combine(shown.work, writing.offeringUndo) { work, improved ->
    work.copy(recalled = work.recalled.takeUnless { improved }, improved = improved)
  }

  fun show(chatId: Uuid) {
    recalls.makeFinal()
    edits.reset()
    writing.onChatShown(chatId)
  }

  fun on(page: ChatPage, intent: MessageIntent) {
    when (intent) {
      is MessageIntent.Editing -> edits.on(intent, onSave = ::actionRun)
      MessageIntent.Undo -> recalls.undo()
      MessageIntent.UndoImproveWriting -> writing.undo()
      MessageIntent.RetryWrite -> retryWrite(page)
      is MessageIntent.Copied -> {
        if (intent.what != CopiedText.Link) actionRun()
        if (!copyShowsItsOwnConfirmation) shown.scope.launch { shown.say(intent.what.confirmation()) }
      }
      is MessageIntent.Composer -> edits.leaveEditThen {
        actionRun()
        writing.start(page, intent)
      }
      is MessageIntent.Acting -> edits.leaveEditThen {
        actionRun()
        act(page, intent)
      }
    }
  }

  fun beforeSend(send: () -> Unit) = edits.leaveEditThen {
    recalls.makeFinal()
    writing.endUndo()
    send()
  }

  private fun actionRun() {
    recalls.makeFinal()
    writing.endUndo()
    shown.note.update { note -> note?.takeUnless { it.endsAtAction } }
  }

  private fun act(page: ChatPage, intent: MessageIntent.Acting) {
    val chatId = page.chat.id
    when (intent) {
      is MessageIntent.StartEdit -> edits.start(page, intent.id)
      is MessageIntent.Continue -> sender.continueMessage(page, intent.id)
      is MessageIntent.NewSwipe -> sender.swipe(page, intent.id)
      is MessageIntent.RetrySide -> retrySide(page, intent.id)
      is MessageIntent.ShowSwipe -> changes.write(chatId, MessageWrite.SwitchSwipe(intent.id, intent.index))
      is MessageIntent.SetHidden -> changes.write(chatId, MessageWrite.Hide(setOf(intent.id), intent.hidden))
      is MessageIntent.Recall -> recalls.recall(page, intent.id)
      is MessageIntent.Fork -> changes.fork(page, intent.id)
      is MessageIntent.AskToDelete -> changes.askToDelete(page, setOf(intent.id))
      is MessageIntent.Drawing -> changes.draw(page, intent)
      MessageIntent.ConfirmDelete -> changes.confirmDelete(chatId)
      is MessageIntent.Selecting ->
        selecting.on(page, intent, { changes.write(chatId, it) }, { changes.askToDelete(page, it) })
    }
  }

  private fun retrySide(page: ChatPage, id: Uuid) {
    when (page.messages.firstOrNull { it.id == id }?.sideFailure) {
      is SideFailure.NewSwipe -> sender.swipe(page, id)
      is SideFailure.Continue -> sender.continueMessage(page, id)
      null -> Unit
    }
  }

  private fun retryWrite(page: ChatPage) {
    val note = shown.note.value as? ChatNote.NotDone ?: return
    shown.note.value = null
    when (val write = note.write) {
      is MessageWrite.Edit -> edits.on(MessageIntent.SaveEdit, onSave = ::actionRun)
      is MessageWrite.Recall -> edits.leaveEditThen { recalls.recall(page, write.id) }
      is MessageWrite.Fork -> edits.leaveEditThen { changes.fork(page, write.id) }
      is MessageWrite.PutBack -> recalls.undo()
      is MessageWrite.Stored -> changes.write(page.chat.id, write)
    }
  }
}

private suspend fun CopiedText.confirmation(): String = when (this) {
  CopiedText.OneMessage, CopiedText.Link -> getString(Res.string.message_copied)
  is CopiedText.Selection -> getPluralString(Res.plurals.messages_copied, count, count)
}
