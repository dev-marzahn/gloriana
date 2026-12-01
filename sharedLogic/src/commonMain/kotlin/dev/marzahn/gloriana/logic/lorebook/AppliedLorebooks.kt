package dev.marzahn.gloriana.logic.lorebook

import kotlin.uuid.Uuid

enum class LorebookScope { Chat, Persona, Character, Global }

data class AppliedLorebook(val lorebook: Lorebook, val scope: LorebookScope)

internal data class Attachment(val lorebookId: Uuid, val target: AttachTarget)

internal val AttachTarget.scope: LorebookScope
  get() = when (this) {
    is AttachTarget.Chat -> LorebookScope.Chat
    is AttachTarget.Persona -> LorebookScope.Persona
    is AttachTarget.Character -> LorebookScope.Character
  }

internal fun eachOnce(lorebooks: List<Lorebook>, attachments: List<Attachment>): List<AppliedLorebook> {
  val attachedScope = attachments
    .groupBy({ it.lorebookId }, { it.target.scope })
    .mapValues { (_, scopes) -> scopes.min() }
  return lorebooks.mapNotNull { lorebook ->
    val scope = if (lorebook.global) LorebookScope.Global else attachedScope[lorebook.id]
    scope?.let { AppliedLorebook(lorebook, it) }
  }
}
