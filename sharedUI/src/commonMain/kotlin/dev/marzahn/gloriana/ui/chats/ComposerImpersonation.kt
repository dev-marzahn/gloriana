package dev.marzahn.gloriana.ui.chats

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import dev.marzahn.gloriana.logic.generation.ImpersonationWriter
import dev.marzahn.gloriana.logic.generation.LiveImpersonation
import dev.marzahn.gloriana.logic.generation.ReplyFailure
import dev.marzahn.gloriana.logic.generation.ReplyStartResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

internal class ComposerImpersonation(
  private val impersonations: ImpersonationWriter,
  private val drafts: ChatDrafts,
  private val prompts: ChatPrompts,
  private val sender: ChatSender,
  private val composer: ShownComposer,
  scope: CoroutineScope,
) {
  private val composerBefore = mutableMapOf<Uuid, String>()
  private val failedWhileAway = mutableMapOf<Uuid, ReplyFailure>()

  init {
    scope.launch {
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
        composer.focusIfShown(chatId)
      }
      is LiveImpersonation.Failed -> {
        composerBefore[chatId]?.let(field::setTextAndPlaceCursorAtEnd)
        ended(chatId)
        if (composer.shows(chatId)) {
          prompts.note.value = ChatNote.ImpersonateFailed(live.failure)
        } else {
          failedWhileAway[chatId] = live.failure
        }
      }
    }
  }

  fun shown(chatId: Uuid) {
    failedWhileAway.remove(chatId)?.let { prompts.note.value = ChatNote.ImpersonateFailed(it) }
  }

  private fun ended(chatId: Uuid) {
    composerBefore.remove(chatId)
    impersonations.forget(chatId)
  }
}
