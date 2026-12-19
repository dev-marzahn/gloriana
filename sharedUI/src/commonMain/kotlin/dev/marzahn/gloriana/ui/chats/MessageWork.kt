package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.chat.MessageActions
import dev.marzahn.gloriana.logic.chat.fork.ChatFork
import dev.marzahn.gloriana.logic.chat.fork.ForkResult
import dev.marzahn.gloriana.logic.generation.ImpersonationWriter
import dev.marzahn.gloriana.logic.generation.MessageRemovals
import dev.marzahn.gloriana.logic.generation.ReplyWriter
import dev.marzahn.gloriana.logic.rendering.storage.ChatScriptsAllowed
import dev.marzahn.gloriana.logic.rendering.storage.TierOverrideRepository
import dev.marzahn.gloriana.logic.writing.WritingImprover
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

internal class MessageWork(
  private val actions: MessageActions,
  private val removals: MessageRemovals,
  private val replies: ReplyWriter,
  private val chatFork: ChatFork,
  private val tierOverrides: TierOverrideRepository,
  private val chatScriptsAllowed: ChatScriptsAllowed,
  impersonations: ImpersonationWriter,
  writingImprover: WritingImprover,
  drafts: ChatDrafts,
  private val prompts: ChatPrompts,
  private val sender: ChatSender,
  keyUnlock: ChatKeyUnlock,
  shownChat: () -> Uuid?,
  private val scope: CoroutineScope,
) {
  private val state = MutableStateFlow(MessageWorkUi.Idle)
  private val forkedChats = Channel<Uuid>(Channel.BUFFERED)
  private val composer = ShownComposer(shownChat)
  private val selecting = MessageSelecting(state)
  private val recalls = MessageRecalls(state, prompts, actions, removals, drafts, composer, scope)
  private val impersonation = ComposerImpersonation(impersonations, drafts, prompts, sender, composer, scope)
  private val improvement = ComposerImprovement(writingImprover, drafts, prompts, keyUnlock, composer, scope)
  val drawOverrides = MessageDrawOverrides(tierOverrides, chatScriptsAllowed, prompts, scope, ::write)

  val edits = MessageEditing(state, prompts, actions, scope, onSave = ::actionRun)
  val ui: Flow<MessageWorkUi> = combine(state, improvement.offeringUndo) { work, improved ->
    work.copy(recalled = work.recalled.takeUnless { improved }, improved = improved)
  }
  val focusComposer: SharedFlow<Unit> = composer.focusRequests
  val forked: Flow<Uuid> = forkedChats.receiveAsFlow()

  fun show(chatId: Uuid) {
    recalls.makeFinal()
    state.value = MessageWorkUi.Idle
    edits.reset()
    impersonation.shown(chatId)
    improvement.shown(chatId)
  }

  fun on(page: ChatPage, intent: MessageIntent) {
    when (intent) {
      is MessageIntent.Editing -> edits.on(intent)
      MessageIntent.Undo -> recalls.undo()
      MessageIntent.UndoImproveWriting -> improvement.undo()
      MessageIntent.RetryWrite -> retryWrite(page)
      is MessageIntent.Copied -> {
        if (intent.what != CopiedText.Link) actionRun()
        if (!copyShowsItsOwnConfirmation) scope.launch { prompts.copied(intent.what) }
      }
      is MessageIntent.Composer -> edits.leaveEditThen {
        actionRun()
        when (intent) {
          MessageIntent.Impersonate -> impersonation.start(page)
          MessageIntent.ImproveWriting -> improvement.start(page)
        }
      }
      is MessageIntent.Acting -> edits.leaveEditThen {
        actionRun()
        act(page, intent)
      }
    }
  }

  fun beforeSend(send: () -> Unit) = edits.leaveEditThen {
    recalls.makeFinal()
    improvement.endUndo()
    send()
  }

  private fun actionRun() {
    recalls.makeFinal()
    improvement.endUndo()
    prompts.note.update { note -> note?.takeUnless { it.endsAtAction } }
  }

  private fun act(page: ChatPage, intent: MessageIntent.Acting) {
    val chatId = page.chat.id
    when (intent) {
      is MessageIntent.StartEdit -> edits.start(page, intent.id)
      is MessageIntent.Continue -> sender.generate(page) { replies.continueMessage(chatId, intent.id) }
      is MessageIntent.NewSwipe -> sender.generate(page) { replies.swipe(chatId, intent.id) }
      is MessageIntent.RetrySide -> retrySide(page, intent.id)
      is MessageIntent.ShowSwipe -> write(chatId, MessageWrite.SwitchSwipe(intent.id, intent.index))
      is MessageIntent.SetHidden -> write(chatId, MessageWrite.Hide(setOf(intent.id), intent.hidden))
      is MessageIntent.Recall -> recalls.recall(page, intent.id)
      is MessageIntent.Fork -> fork(page, intent.id)
      is MessageIntent.AskToDelete -> askToDelete(page, setOf(intent.id))
      is MessageIntent.Drawing -> drawOverrides.on(page, intent)
      MessageIntent.ConfirmDelete -> confirmDelete(chatId)
      is MessageIntent.Selecting -> selecting.on(page, intent, { write(chatId, it) }, { askToDelete(page, it) })
    }
  }

  private fun fork(page: ChatPage, messageId: Uuid) {
    if (!page.canGoOn || state.value.forking) return
    state.update { it.copy(forking = true) }
    scope.launch {
      val forkedTitle = forkTitle(page.chat.title)
      val result = chatFork.fork(page.chat.id, messageId) { forkedTitle }
      state.update { it.copy(forking = false) }
      when (result) {
        is ForkResult.Forked -> {
          prompts.forked(page.chat.title, result.leftOutGenerating)
          forkedChats.send(result.chatId)
        }
        ForkResult.StorageFull ->
          prompts.note.value = ChatNote.NotDone(MessageWrite.Fork(messageId), storageFull = true)
        ForkResult.Failed ->
          prompts.note.value = ChatNote.NotDone(MessageWrite.Fork(messageId), storageFull = false)
        ForkResult.ChatGone, ForkResult.CharacterGone, ForkResult.MessageGone -> Unit
      }
    }
  }

  private fun retrySide(page: ChatPage, id: Uuid) {
    val chatId = page.chat.id
    when (page.messages.firstOrNull { it.id == id }?.sideFailure) {
      is SideFailure.NewSwipe -> sender.generate(page) { replies.swipe(chatId, id) }
      is SideFailure.Continue -> sender.generate(page) { replies.continueMessage(chatId, id) }
      null -> Unit
    }
  }

  private fun write(chatId: Uuid, write: MessageWrite.Stored, onComplete: (Boolean) -> Unit = {}) {
    scope.launch {
      val result = when (write) {
        is MessageWrite.Hide -> actions.setHidden(chatId, write.ids, write.hidden)
        is MessageWrite.Delete -> removals.deleteMessages(chatId, write.ids)
        is MessageWrite.SwitchSwipe -> actions.showSwipe(write.id, write.index)
        is MessageWrite.DrawAs -> drawOverrides.save(chatId, write.id, write.tier)
        is MessageWrite.ChatTierOverride -> drawOverrides.saveChatOverride(chatId, write.tier)
        is MessageWrite.ChatScriptsAllowed -> drawOverrides.saveChatScriptsAllowed(chatId, write.allowed)
      }
      if (result.failed) prompts.note.value = ChatNote.NotDone(write, result.storageFull)
      onComplete(result == MessageActionResult.Done)
    }
  }

  private fun retryWrite(page: ChatPage) {
    val note = prompts.note.value as? ChatNote.NotDone ?: return
    prompts.note.value = null
    when (val write = note.write) {
      is MessageWrite.Edit -> edits.on(MessageIntent.SaveEdit)
      is MessageWrite.Recall -> edits.leaveEditThen { recalls.recall(page, write.id) }
      is MessageWrite.Fork -> edits.leaveEditThen { fork(page, write.id) }
      is MessageWrite.PutBack -> recalls.undo()
      is MessageWrite.Stored -> write(page.chat.id, write)
    }
  }

  private fun askToDelete(page: ChatPage, ids: Set<Uuid>) {
    val messages = page.messages.filter { it.id in ids }
    if (messages.isEmpty()) return
    prompts.ask.value = ChatAsk.DeleteMessages(
      ids = messages.map { it.id }.toSet(),
      swipes = messages.sumOf { it.storedSwipes },
      takesWriting = messages.any { it.beingWritten },
      fromSelection = state.value.selection != null,
    )
  }

  private fun confirmDelete(chatId: Uuid) {
    val ask = prompts.ask.value as? ChatAsk.DeleteMessages ?: return
    if (ask.busy) return
    prompts.ask.value = ask.copy(busy = true)
    if (ask.fromSelection) state.update { it.copy(selection = null) }
    scope.launch {
      val result = removals.deleteMessages(chatId, ask.ids)
      prompts.ask.update { open -> open.takeUnless { it is ChatAsk.DeleteMessages } }
      if (result.failed) prompts.note.value = ChatNote.NotDone(MessageWrite.Delete(ask.ids), result.storageFull)
    }
  }
}

internal val MessageActionResult.failed: Boolean
  get() = this == MessageActionResult.StorageFull || this == MessageActionResult.Failed

internal val MessageActionResult.storageFull: Boolean get() = this == MessageActionResult.StorageFull
