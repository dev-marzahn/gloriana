package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.characters.CardRegexScriptStore
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScope
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScriptRepository
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScriptTarget
import dev.marzahn.gloriana.logic.storage.IdFactory
import kotlinx.serialization.json.JsonObject
import kotlin.uuid.Uuid

internal class CardRegexScripts(
  private val repository: RegexScriptRepository,
  private val ids: IdFactory,
) : CardRegexScriptStore {
  override suspend fun attachFromFile(characterId: Uuid, scripts: List<JsonObject>) {
    val target = RegexScriptTarget.Character(characterId)
    val unmatched = repository.forTarget(target).toMutableList()
    val keptIds = HashSet<Uuid>()
    for (entry in scripts) {
      val parsed = RegexScriptJson.fromJsonObject(entry, ids.newId(), setOf(RegexScope.Character)) ?: continue
      val match = takeMatch(unmatched, parsed)
      val toSave = if (match != null) parsed.copy(id = match.id) else parsed
      repository.save(toSave)
      val currentTargets = if (match != null) repository.targetsOf(match.id).toSet() else emptySet()
      repository.setTargets(toSave.id, currentTargets + target)
      keptIds += toSave.id
    }
    for (stale in unmatched) {
      if (stale.id in keptIds) continue
      val remainingTargets = repository.targetsOf(stale.id).toSet() - target
      if (remainingTargets.isEmpty() && stale.scopes == setOf(RegexScope.Character)) {
        repository.delete(stale.id)
      } else {
        repository.setTargets(stale.id, remainingTargets)
      }
    }
  }

  override suspend fun cardScripts(characterId: Uuid): List<JsonObject> =
    repository.forTarget(RegexScriptTarget.Character(characterId)).map(RegexScriptJson::toJsonObject)

  private fun takeMatch(pool: MutableList<RegexScript>, incoming: RegexScript): RegexScript? {
    val index = incoming.sourceId?.let { id -> pool.indexOfFirst { it.sourceId == id } }
      ?.takeIf { it >= 0 }
      ?: pool.indexOfFirst { it.sourceId == null && it.scriptName == incoming.scriptName }
    return if (index >= 0) pool.removeAt(index) else null
  }
}
