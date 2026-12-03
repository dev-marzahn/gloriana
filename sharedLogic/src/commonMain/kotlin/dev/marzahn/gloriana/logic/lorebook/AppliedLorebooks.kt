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

internal fun eachOnce(
  lorebooksByName: List<Lorebook>,
  attachmentsInAttachOrder: List<Attachment>,
): List<AppliedLorebook> {
  val attached = lorebooksByName.filterNot { it.global }.associateBy { it.id }
  val attachedInScopeOrder = attachmentsInAttachOrder
    .sortedBy { it.target.scope }
    .distinctBy { it.lorebookId }
    .mapNotNull { attachment -> attached[attachment.lorebookId]?.let { AppliedLorebook(it, attachment.target.scope) } }
  return attachedInScopeOrder + lorebooksByName.filter { it.global }.map { AppliedLorebook(it, LorebookScope.Global) }
}
