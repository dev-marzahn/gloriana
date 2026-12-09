package dev.marzahn.gloriana.logic.regexscripts.storage

import dev.marzahn.gloriana.logic.storage.SaveStep
import dev.marzahn.gloriana.logic.storage.UpdatedAtClock
import kotlin.uuid.Uuid

internal class RegexSetLinkSaves(
  private val dao: RegexSetDao,
  private val clock: UpdatedAtClock,
) {
  fun ofChat(setIds: List<Uuid>) = SaveStep { chatId ->
    val ordered = setIds.distinct()
    if (ordered.isEmpty()) return@SaveStep
    val now = clock.now()
    ordered.forEachIndexed { index, setId ->
      check(dao.findSet(setId) != null) { "Regex set $setId is missing" }
      dao.upsertAttachment(
        ChatRegexSetEntity(
          chatId = chatId,
          setId = setId,
          attachedAt = now + index,
          updatedAt = now,
        ),
      )
    }
  }
}
