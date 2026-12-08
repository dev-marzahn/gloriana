package dev.marzahn.gloriana.logic.lorebook.storage

import dev.marzahn.gloriana.logic.lorebook.AttachChanges
import dev.marzahn.gloriana.logic.lorebook.AttachTarget
import dev.marzahn.gloriana.logic.lorebook.CardPickChange
import dev.marzahn.gloriana.logic.lorebook.CharacterLorebookChanges
import dev.marzahn.gloriana.logic.storage.SaveStep
import kotlin.uuid.Uuid

internal class LorebookLinkSaves(private val rows: AttachmentRows) {
  fun ofCharacter(changes: CharacterLorebookChanges) = SaveStep { characterId ->
    linking(AttachTarget.Character(characterId), changes.attach)
    when (val pick = changes.cardPick) {
      is CardPickChange.Picked -> rows.pickForCard(pick.lorebookId, characterId)
      CardPickChange.None -> rows.pickNoneForCard(characterId)
      null -> Unit
    }
  }

  fun ofPersona(changes: AttachChanges) = SaveStep { personaId -> linking(AttachTarget.Persona(personaId), changes) }

  fun ofChat(lorebookIds: List<Uuid>) = SaveStep { chatId ->
    lorebookIds.forEach { lorebookId -> rows.attach(lorebookId, AttachTarget.Chat(chatId)) }
  }

  private suspend fun linking(target: AttachTarget, changes: AttachChanges) {
    changes.detached.forEach { lorebookId -> rows.detach(lorebookId, target) }
    changes.attached.forEach { lorebookId -> rows.attach(lorebookId, target) }
  }
}
