package dev.marzahn.gloriana.logic.regexscripts.storage

import dev.marzahn.gloriana.logic.storage.RegexScriptLinkRemoval
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.Tombstones
import kotlin.uuid.Uuid

internal class RegexScriptLinkRemovals(
  private val dao: RegexScriptDao,
  private val tombstones: Tombstones,
) : RegexScriptLinkRemoval {
  override suspend fun inDeleteOfCharacter(characterId: Uuid) = removeLinksTo(RegexTargetKind.Character, characterId)

  override suspend fun inDeleteOfPreset(presetId: Uuid) = removeLinksTo(RegexTargetKind.Preset, presetId)

  private suspend fun removeLinksTo(kind: RegexTargetKind, targetId: Uuid) {
    val links = dao.linksTo(kind, targetId)
    if (links.isNotEmpty()) {
      dao.deleteLinksTo(kind, targetId)
      tombstones.record(
        RegexScriptLinksEntityType,
        *links.map { RowKey.JoinRow(it.scriptId, it.targetId) }.toTypedArray(),
      )
    }
    if (dao.findTargetConsent(kind, targetId) != null) {
      dao.deleteTargetConsent(kind, targetId)
      tombstones.record(RegexTargetConsentEntityType, RowKey.Row(targetId))
    }
  }
}
