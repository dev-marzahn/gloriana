package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.chat.MessageActionResult
import dev.marzahn.gloriana.logic.rendering.storage.ChatScriptsAllowed
import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import dev.marzahn.gloriana.logic.rendering.storage.TierOverrideRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.uuid.Uuid

internal class MessageDrawOverrides(
  private val tierOverrides: TierOverrideRepository,
  private val chatScriptsAllowed: ChatScriptsAllowed,
  private val prompts: ChatPrompts,
  private val scope: CoroutineScope,
  private val runStored: (Uuid, MessageWrite.Stored, onComplete: (Boolean) -> Unit) -> Unit,
) {
  fun on(page: ChatPage, intent: MessageIntent.Drawing) {
    when (intent) {
      is MessageIntent.AskToDrawAs -> prompts.ask.value = ChatAsk.DrawMessage(intent.id)
      is MessageIntent.SetDrawAs -> set(page, intent.id, intent.tier)
    }
  }

  fun onDisplay(page: ChatPage, intent: ChatIntent.DrawWrite) {
    when (intent) {
      is ChatIntent.SetChatTierOverride -> runStored(page.chat.id, MessageWrite.ChatTierOverride(intent.tier), {})
      is ChatIntent.SetChatScriptsAllowed ->
        runStored(page.chat.id, MessageWrite.ChatScriptsAllowed(intent.allowed), {})
      is ChatIntent.RunChatScripts ->
        runStored(page.chat.id, MessageWrite.ChatScriptsAllowed(allowed = true), intent.onComplete)
    }
  }

  suspend fun save(chatId: Uuid, messageId: Uuid, tier: RenderingTier?): MessageActionResult =
    runWrite { tierOverrides.setMessageOverride(chatId, messageId, tier) }

  suspend fun saveChatOverride(chatId: Uuid, tier: RenderingTier?): MessageActionResult =
    runWrite { tierOverrides.setChatOverride(chatId, tier) }

  suspend fun saveChatScriptsAllowed(chatId: Uuid, allowed: Boolean): MessageActionResult =
    runWrite { chatScriptsAllowed.setAllowed(chatId, allowed) }

  private suspend inline fun runWrite(crossinline write: suspend () -> Unit): MessageActionResult =
    failingAs({ if (it.isStorageFull()) MessageActionResult.StorageFull else MessageActionResult.Failed }) {
      write()
      MessageActionResult.Done
    }

  private fun set(page: ChatPage, messageId: Uuid, tier: RenderingTier?) {
    if (tier == page.display.messageOverrides[messageId]) {
      prompts.ask.update { open -> open.takeUnless { it is ChatAsk.DrawMessage } }
      return
    }
    val open = prompts.ask.value as? ChatAsk.DrawMessage
    if (open?.saving == true) return
    if (open != null) prompts.ask.value = open.copy(saving = true)
    scope.launch {
      val result = save(page.chat.id, messageId, tier)
      prompts.ask.update { current -> current.takeUnless { it is ChatAsk.DrawMessage } }
      if (result.failed) {
        prompts.note.value = ChatNote.NotDone(MessageWrite.DrawAs(messageId, tier), result.storageFull)
      }
    }
  }
}
