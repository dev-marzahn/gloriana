package dev.marzahn.gloriana.logic.prompt

import dev.marzahn.gloriana.logic.lorebook.activation.GenerationType
import dev.marzahn.gloriana.logic.presets.WrapperPrompt

enum class PromptAsk(internal val closingInstruction: WrapperPrompt?, internal val generationType: GenerationType) {
  NextReply(null, GenerationType.Normal),
  NewSwipe(null, GenerationType.Swipe),
  Continuation(WrapperPrompt.ContinueNudge, GenerationType.Continue),
  Impersonation(WrapperPrompt.Impersonation, GenerationType.Impersonate),
}
