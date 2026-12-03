package dev.marzahn.gloriana.logic.lorebook

import dev.marzahn.gloriana.logic.lorebook.storage.LorebookAttachmentDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlin.uuid.Uuid

class LorebookLinks internal constructor(private val attachments: LorebookAttachmentDao) {
  fun ofCharacter(characterId: Uuid): Flow<CharacterLorebooks> = combine(
    attachments.observeLinks(characterId),
    attachments.observeCardLorebookNone(characterId),
  ) { rows, none ->
    val picked = rows.firstOrNull { it.pickedForCard }?.let { CardPickChange.Picked(it.lorebookId) }
    CharacterLorebooks(
      attached = rows.mapTo(HashSet()) { it.lorebookId },
      card = CardLorebook(
        broughtByFile = rows.firstOrNull { it.broughtByFile }?.lorebookId,
        pick = if (none) CardPickChange.None else picked ?: CardPick.Starting,
      ),
    )
  }
}

sealed interface CardPick {
  data object Starting : CardPick
}

sealed interface CardPickChange : CardPick {
  data class Picked(val lorebookId: Uuid) : CardPickChange

  data object None : CardPickChange

  companion object {
    fun to(lorebookId: Uuid?): CardPickChange = lorebookId?.let(::Picked) ?: None
  }
}

data class CardLorebook(val broughtByFile: Uuid?, val pick: CardPick) {
  fun among(attached: Set<Uuid>): Uuid? = when (pick) {
    is CardPickChange.Picked -> pick.lorebookId
    CardPick.Starting -> broughtByFile
    CardPickChange.None -> null
  }?.takeIf { it in attached }

  companion object {
    val Starting = CardLorebook(broughtByFile = null, CardPick.Starting)
  }
}

data class CharacterLorebooks(val attached: Set<Uuid>, val card: CardLorebook) {
  val cardLorebook: Uuid? get() = card.among(attached)

  fun attaching(lorebookId: Uuid) = copy(attached = attached + lorebookId)

  fun detaching(lorebookId: Uuid) = copy(attached = attached - lorebookId)

  fun pickingForCard(lorebookId: Uuid?): CharacterLorebooks =
    if (cardLorebook == lorebookId) this else copy(card = card.copy(pick = CardPickChange.to(lorebookId)))

  fun changesSince(baseline: CharacterLorebooks) = CharacterLorebookChanges(
    AttachChanges.between(baseline.attached, attached),
    cardPick = if (cardLorebook == baseline.cardLorebook) null else CardPickChange.to(cardLorebook),
  )

  companion object {
    val None = CharacterLorebooks(emptySet(), CardLorebook.Starting)
  }
}

data class AttachChanges(val attached: Set<Uuid> = emptySet(), val detached: Set<Uuid> = emptySet()) {
  companion object {
    val None = AttachChanges()

    fun between(before: Set<Uuid>, after: Set<Uuid>) = AttachChanges(after - before, before - after)
  }
}

data class CharacterLorebookChanges(
  val attach: AttachChanges = AttachChanges.None,
  val cardPick: CardPickChange? = null,
)
