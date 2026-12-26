package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import dev.marzahn.gloriana.logic.generation.ImpersonationWriter
import dev.marzahn.gloriana.logic.generation.LiveImpersonation
import dev.marzahn.gloriana.logic.generation.ReplyStartResult
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

internal class ComposerImpersonation(
  private val impersonations: ImpersonationWriter,
  private val drafts: ChatDrafts,
  private val shown: ShownChat,
  private val sender: ChatSender,
) {
  private val composerBefore = mutableMapOf<Uuid, String>()
  private val failures = NotesForReturn(shown)

  init {
    shown.scope.launch {
      impersonations.impersonations.collect { live -> live.forEach { (chatId, run) -> seen(chatId, run) } }
    }
  }

  fun start(page: ChatPage) {
    val chatId = page.chat.id
    sender.generate(page) {
      composerBefore[chatId] = drafts.current(chatId)
      impersonations.impersonate(chatId).also { started ->
        if (started != ReplyStartResult.Impersonating) composerBefore.remove(chatId)
      }
    }
  }

  private fun seen(chatId: Uuid, live: LiveImpersonation) {
    val field = drafts.field(chatId)
    when (live) {
      is LiveImpersonation.Writing -> field.setTextAndPlaceCursorAtEnd(live.arrived)
      is LiveImpersonation.Written -> {
        field.setTextAndPlaceCursorAtEnd(live.text)
        ended(chatId)
        shown.focusComposerIfShown(chatId)
      }
      is LiveImpersonation.Failed -> {
        composerBefore[chatId]?.let(field::setTextAndPlaceCursorAtEnd)
        failures.showOrKeep(chatId, ChatNote.ImpersonateFailed(live.failure, live.connection))
        ended(chatId)
      }
    }
  }

  fun onChatShown(chatId: Uuid) = failures.onChatShown(chatId)

  private fun ended(chatId: Uuid) {
    composerBefore.remove(chatId)
    impersonations.forget(chatId)
  }
}
