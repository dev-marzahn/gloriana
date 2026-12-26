package dev.marzahn.gloriana.ui.chats

import kotlinx.coroutines.flow.Flow
import kotlin.uuid.Uuid

internal class ComposerWriting(
  private val impersonation: ComposerImpersonation,
  private val improvement: ComposerImprovement,
) {
  val offeringUndo: Flow<Boolean> = improvement.offeringUndo

  fun start(page: ChatPage, intent: MessageIntent.Composer) = when (intent) {
    MessageIntent.Impersonate -> impersonation.start(page)
    MessageIntent.ImproveWriting -> improvement.start(page)
  }

  fun undo() = improvement.undo()

  fun endUndo() = improvement.endUndo()

  fun onChatShown(chatId: Uuid) {
    impersonation.onChatShown(chatId)
    improvement.onChatShown(chatId)
  }
}
