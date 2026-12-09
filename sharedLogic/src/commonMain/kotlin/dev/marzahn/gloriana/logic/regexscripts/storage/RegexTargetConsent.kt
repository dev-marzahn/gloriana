package dev.marzahn.gloriana.logic.regexscripts.storage

import dev.marzahn.gloriana.logic.storage.GlorianaDatabase
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import dev.marzahn.gloriana.logic.storage.writeTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class RegexTargetConsent internal constructor(
  private val database: GlorianaDatabase,
  private val dao: RegexScriptDao,
  private val clock: UpdatedAtClock,
) {
  fun observeAllowed(target: RegexScriptTarget): Flow<Boolean> =
    dao.observeTargetAllowed(RegexScriptLinkEntity.kindOf(target), target.id).map { it == true }

  suspend fun isAllowed(target: RegexScriptTarget): Boolean =
    dao.isTargetAllowed(RegexScriptLinkEntity.kindOf(target), target.id) == true

  suspend fun setAllowed(target: RegexScriptTarget, allowed: Boolean) {
    database.writeTransaction {
      val kind = RegexScriptLinkEntity.kindOf(target)
      val previous = dao.findTargetConsent(kind, target.id)
      dao.upsertTargetConsent(
        RegexTargetConsentEntity(
          targetKind = kind,
          targetId = target.id,
          allowed = allowed,
          updatedAt = clock.updatedAt(previous?.updatedAt),
        ),
      )
    }
  }
}
