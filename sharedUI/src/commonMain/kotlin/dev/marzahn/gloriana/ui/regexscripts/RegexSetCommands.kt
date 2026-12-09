package dev.marzahn.gloriana.ui.regexscripts

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.assets.isStorageFull
import dev.marzahn.gloriana.logic.regexscripts.FindRegexValidator
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSet
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetReads
import dev.marzahn.gloriana.logic.regexscripts.storage.RegexSetRepository
import dev.marzahn.gloriana.ui.components.NotDeleted
import dev.marzahn.gloriana.ui.lists.DeletableLibrary
import dev.marzahn.gloriana.ui.lists.DeleteImpact
import dev.marzahn.gloriana.ui.lists.LastDeleted
import dev.marzahn.gloriana.ui.lists.StoredDeletes
import dev.marzahn.gloriana.ui.lists.readChatsLeftImpact
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.snack_saved
import dev.marzahn.gloriana.ui.state.SaveFailure
import dev.marzahn.gloriana.ui.state.UnsavedSaves
import dev.marzahn.gloriana.ui.state.refusalOrWrite
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString
import kotlin.uuid.Uuid

sealed interface RegexSetSaveRefusal {
  data object NoSetName : RegexSetSaveRefusal

  data class InvalidReplacement(val scriptId: Uuid) : RegexSetSaveRefusal
}

private class RegexSetLibrary(
  private val repository: RegexSetRepository,
  private val reads: RegexSetReads,
) : DeletableLibrary {
  override suspend fun idsInListOrder(): List<Uuid> = reads.idsNewestFirst()

  override suspend fun deleteImpact(id: Uuid): DeleteImpact = readChatsLeftImpact { reads.chatCount(id) }

  override suspend fun delete(id: Uuid): NotDeleted? = failingAs(NotDeleted.Failed) {
    repository.delete(id)
    null
  }
}

class RegexSetCommands(
  private val repository: RegexSetRepository,
  reads: RegexSetReads,
  private val sessions: RegexSetSessions,
  private val validator: FindRegexValidator,
  private val scope: ApplicationScope,
  private val messages: AppMessages,
) {
  val deletions = LastDeleted()

  val deletes = StoredDeletes(RegexSetLibrary(repository, reads), sessions.storedWork, deletions, scope, messages)

  fun save(
    edited: EditedRegexSet,
    invalidDepthScriptIds: Set<Uuid> = emptySet(),
    onRefused: (RegexSetSaveRefusal) -> Unit = {},
  ) {
    val saves = sessions.saves(edited)
    saves.startUnless(
      ready = { session, _ -> session.canSave(edited) },
      refusal = { set -> firstRefusal(set, invalidDepthScriptIds) },
      refused = { session, refusal ->
        when (refusal) {
          RegexSetSaveRefusal.NoSetName -> session.copy(nameMissing = true)
          is RegexSetSaveRefusal.InvalidReplacement -> session.copy(invalidReplacement = true)
        }
      },
      started = { it.copy(notSaved = null, nameMissing = false, invalidReplacement = false) },
    ).refusalOrWrite { draft ->
      startWriting(edited, saves, draft, onRefused)
    }?.let(onRefused)
  }

  private fun firstRefusal(set: RegexSet, invalidDepthScriptIds: Set<Uuid>): RegexSetSaveRefusal? {
    if (set.name.isBlank()) return RegexSetSaveRefusal.NoSetName
    val bad = set.scripts.firstOrNull { script -> script.isInvalidForSave(invalidDepthScriptIds) }
    return bad?.let { RegexSetSaveRefusal.InvalidReplacement(it.id) }
  }

  private fun startWriting(
    edited: EditedRegexSet,
    saves: UnsavedSaves<RegexSetSession, RegexSet>,
    draft: RegexSet,
    onRefused: (RegexSetSaveRefusal) -> Unit,
  ) {
    val set = draft.copy(name = draft.name.trim())
    scope.launch {
      val invalidFinds = validator.invalidScriptIds(set.scripts)
      val firstBad = set.scripts.firstOrNull { it.id in invalidFinds }
      if (firstBad != null) {
        saves.notSaved { it.copy(invalidReplacement = true) }
        onRefused(RegexSetSaveRefusal.InvalidReplacement(firstBad.id))
        return@launch
      }
      val failure = failingAs({ error -> if (error.isStorageFull()) SaveFailure.Storage else SaveFailure.Other }) {
        repository.save(set)
        null
      }
      when (failure) {
        null -> {
          saves.saved(set) { session ->
            val cleared = session.copy(invalidDepthFields = emptySet())
            if (edited is EditedRegexSet.New) cleared.copy(unsaved = null, saved = true) else cleared
          }
          messages.show(AppMessage(getString(Res.string.snack_saved, set.name)))
        }
        else -> saves.notSaved { it.copy(notSaved = failure) }
      }
    }
  }
}

private fun RegexScript.isInvalidForSave(invalidDepthScriptIds: Set<Uuid>): Boolean {
  val min = minDepth
  val max = maxDepth
  return scriptName.isBlank() ||
    findRegex.isBlank() ||
    id in invalidDepthScriptIds ||
    (min != null && max != null && max < min)
}
