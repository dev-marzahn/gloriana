package dev.marzahn.gloriana.logic.regexscripts.storage

import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.RowKey
import dev.marzahn.gloriana.logic.storage.Tombstones
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.uuid.Uuid

class RegexScriptRepository internal constructor(
  private val database: GlorianaDatabase,
  private val dao: RegexScriptDao,
  private val clock: UpdatedAtClock,
  private val tombstones: Tombstones,
) {
  fun observeAll(): Flow<List<RegexScript>> = dao.observeAll().map { rows -> rows.map(RegexScriptEntity::script) }

  suspend fun all(): List<RegexScript> = dao.all().map(RegexScriptEntity::script)

  suspend fun find(id: Uuid): RegexScript? = dao.find(id)?.script

  fun observeForTarget(target: RegexScriptTarget): Flow<List<RegexScript>> =
    dao.observeForTarget(RegexScriptLinkEntity.kindOf(target), target.id)
      .map { rows -> rows.map(RegexScriptEntity::script) }

  suspend fun forTarget(target: RegexScriptTarget): List<RegexScript> =
    dao.forTarget(RegexScriptLinkEntity.kindOf(target), target.id).map(RegexScriptEntity::script)

  suspend fun targetsOf(scriptId: Uuid): List<RegexScriptTarget> =
    dao.linksOf(scriptId).map(RegexScriptLinkEntity::toTarget)

  suspend fun save(script: RegexScript) {
    database.writeTransaction {
      val previous = dao.find(script.id)
      val position = previous?.position ?: dao.nextPosition()
      val updatedAt = clock.updatedAt(previous?.updatedAt)
      dao.upsert(RegexScriptEntity(script, position, updatedAt))
      val droppedLinks = dao.linksOf(script.id).filterNot { it.targetKind.scope() in script.scopes }
      if (droppedLinks.isNotEmpty()) {
        droppedLinks.forEach { dao.deleteLink(it.scriptId, it.targetKind, it.targetId) }
        tombstones.record(
          RegexScriptLinksEntityType,
          *droppedLinks.map { RowKey.JoinRow(it.scriptId, it.targetId) }.toTypedArray(),
        )
      }
    }
  }

  suspend fun reorder(orderedIds: List<Uuid>) {
    database.writeTransaction {
      val stored = dao.all()
      val byId = stored.associateBy { it.script.id }
      val requested = orderedIds.distinct().mapNotNull(byId::get)
      val requestedIds = requested.map { it.script.id }.toSet()
      val fullOrder = requested + stored.filterNot { it.script.id in requestedIds }
      val now = clock.now()
      fullOrder.forEachIndexed { index, existing ->
        if (existing.position != index.toLong()) {
          dao.place(existing.script.id, index.toLong(), clock.updatedAt(existing.updatedAt, now))
        }
      }
    }
  }

  suspend fun setTargets(scriptId: Uuid, targets: Set<RegexScriptTarget>): Boolean = database.writeTransaction {
    val stored = dao.find(scriptId) ?: return@writeTransaction false
    if (targets.any { RegexScriptLinkEntity.kindOf(it).scope() !in stored.script.scopes }) {
      return@writeTransaction false
    }
    val existing = dao.linksOf(scriptId).associateBy { it.toTarget() }
    val now = clock.now()
    val removed = existing.keys - targets
    removed.forEach { target -> dao.deleteLink(scriptId, RegexScriptLinkEntity.kindOf(target), target.id) }
    tombstones.record(
      RegexScriptLinksEntityType,
      *removed.map { RowKey.JoinRow(scriptId, it.id) }.toTypedArray(),
    )
    (targets - existing.keys).forEach { target ->
      dao.upsertLink(RegexScriptLinkEntity.of(scriptId, target, now))
    }
    true
  }

  suspend fun delete(id: Uuid): Boolean = database.writeTransaction {
    dao.find(id) ?: return@writeTransaction false
    val links = dao.linksOf(id)
    dao.deleteLinksOf(id)
    tombstones.record(
      RegexScriptLinksEntityType,
      *links.map { RowKey.JoinRow(it.scriptId, it.targetId) }.toTypedArray(),
    )
    dao.delete(id)
    tombstones.record(RegexScriptsEntityType, RowKey.Row(id))
    true
  }
}

private fun RegexTargetKind.scope(): RegexScope = when (this) {
  RegexTargetKind.Character -> RegexScope.Character
  RegexTargetKind.Preset -> RegexScope.Preset
}
