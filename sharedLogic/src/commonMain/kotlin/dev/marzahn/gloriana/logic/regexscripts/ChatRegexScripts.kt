package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.chat.Chat
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScope
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScriptRepository
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScriptTarget
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexTargetConsent
import kotlin.uuid.Uuid

class ChatRegexScripts(
  private val repository: RegexScriptRepository,
  private val consent: RegexTargetConsent,
) {
  suspend fun forChat(chat: Chat): List<RegexScript> =
    forChat(presetId = chat.presetId, characterIds = chat.characterIds)

  suspend fun forChat(presetId: Uuid, characterIds: List<Uuid>): List<RegexScript> {
    val global = repository.all().filter { RegexScope.Global in it.scopes }
    val presetTarget = RegexScriptTarget.Preset(presetId)
    val preset = if (consent.isAllowed(presetTarget)) repository.forTarget(presetTarget) else emptyList()
    val character = characterIds.flatMap { characterId ->
      val target = RegexScriptTarget.Character(characterId)
      if (consent.isAllowed(target)) repository.forTarget(target) else emptyList()
    }
    val seen = HashSet<Uuid>()
    return (global + preset + character).filter { seen.add(it.id) }
  }

  suspend fun forSummarisation(): List<RegexScript> =
    repository.all()
      .filter { RegexScope.Summarisation in it.scopes }
      .filter { script -> isAllowedForSummarisation(script) }

  private suspend fun isAllowedForSummarisation(script: RegexScript): Boolean {
    val gatedScopes = RegexScope.Character in script.scopes || RegexScope.Preset in script.scopes
    if (!gatedScopes) return true
    val targets = repository.targetsOf(script.id)
    return targets.isNotEmpty() && targets.any { consent.isAllowed(it) }
  }
}
