package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.presets.WrapperPrompt

enum class PromptAsk(internal val closingInstruction: WrapperPrompt?) {
  NextReply(null),
  Continuation(WrapperPrompt.ContinueNudge),
  Impersonation(WrapperPrompt.Impersonation),
}
