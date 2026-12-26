package dev.marzahn.gloriana.ui.chats

import dev.marzahn.gloriana.logic.rendering.storage.RenderingTier
import kotlinx.coroutines.flow.update
import kotlin.uuid.Uuid

internal class MessageDrawOverrides(
  private val shown: ShownChat,
  private val write: (Uuid, MessageWrite.Stored, (Boolean) -> Unit) -> Unit,
) {
  fun on(page: ChatPage, intent: MessageIntent.Drawing) {
    when (intent) {
      is MessageIntent.AskToDrawAs -> shown.ask.value = ChatAsk.DrawMessage(intent.id)
      is MessageIntent.SetDrawAs -> set(page, intent.id, intent.tier)
    }
  }

  private fun set(page: ChatPage, messageId: Uuid, tier: RenderingTier?) {
    if (tier == page.display.messageOverrides[messageId]) {
      closeQuestion()
      return
    }
    val open = shown.ask.value as? ChatAsk.DrawMessage
    if (open?.saving == true) return
    if (open != null) shown.ask.value = open.copy(saving = true)
    write(page.chat.id, MessageWrite.DrawAs(messageId, tier)) { closeQuestion() }
  }

  private fun closeQuestion() = shown.ask.update { open -> open.takeUnless { it is ChatAsk.DrawMessage } }
}
