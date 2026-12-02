package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.presets.ContinuePostfix
import dev.marzahn.gloriana.logic.presets.WrapperPrompt
import kotlin.uuid.Uuid

sealed class PromptAsk(internal val closingInstruction: WrapperPrompt?) {
  data object NextReply : PromptAsk(null)

  data class Continuation(val messageId: Uuid, val postfix: ContinuePostfix) : PromptAsk(WrapperPrompt.ContinueNudge)

  data object Impersonation : PromptAsk(WrapperPrompt.Impersonation)
}
