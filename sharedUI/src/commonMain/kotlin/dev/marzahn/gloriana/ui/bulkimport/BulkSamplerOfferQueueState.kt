package dev.marzahn.gloriana.ui.bulkimport

import dev.marzahn.gloriana.logic.bulkimport.QueuedSamplerOffer
import dev.marzahn.gloriana.logic.presets.OfferChoice
import dev.marzahn.gloriana.logic.presets.OfferChoices
import dev.marzahn.gloriana.logic.presets.PresetSamplers
import dev.marzahn.gloriana.logic.presets.SamplerDifference
import dev.marzahn.gloriana.ui.presets.CopyFailed
import dev.marzahn.gloriana.ui.presets.SamplerOfferPosition
import dev.marzahn.gloriana.ui.presets.SamplerOfferPrompt
import kotlin.uuid.Uuid

data class BulkSamplerOffer(
  val presetId: Uuid,
  override val presetName: String,
  val samplers: PresetSamplers,
  override val choices: List<OfferChoice>,
  override val picked: OfferChoice,
  override val difference: SamplerDifference?,
  override val copying: Boolean = false,
) : SamplerOfferPrompt

data class BulkSamplerCopyError(
  val presetName: String,
  val failure: CopyFailed,
)

data class BulkSamplerQueueState(
  val active: BulkSamplerOffer? = null,
  val position: SamplerOfferPosition? = null,
  val hasMoreAfterActive: Boolean = false,
  val copyErrors: List<BulkSamplerCopyError> = emptyList(),
  val droppedNoConnectionIds: Set<Uuid> = emptySet(),
)

internal data class QueueSnapshot(
  val pending: List<QueuedSamplerOffer> = emptyList(),
  val totalCount: Int = 0,
  val shownCount: Int = 0,
  val pageVisible: Boolean = false,
  val openingNext: Boolean = false,
  val generation: Long = 0,
  val ui: BulkSamplerQueueState = BulkSamplerQueueState(),
)

internal sealed interface EnqueueAction {
  data object None : EnqueueAction

  data class OpenNext(val generation: Long) : EnqueueAction

  data class CheckConnections(val generation: Long) : EnqueueAction
}

internal data class ClaimedOpen(val generation: Long, val offer: QueuedSamplerOffer)

internal data class ClaimedCopy(
  val generation: Long,
  val offer: BulkSamplerOffer,
  val difference: SamplerDifference,
)

internal sealed interface ChoiceDrop {
  data object LastOne : ChoiceDrop

  data class Repicked(val choice: OfferChoice) : ChoiceDrop

  data object Kept : ChoiceDrop
}

internal fun applyOpenChoices(
  current: QueueSnapshot,
  claimed: ClaimedOpen,
  read: OfferChoices,
): Pair<QueueSnapshot, OfferChoice?> = when (read) {
  OfferChoices.Unreadable -> current.copy(
    pending = emptyList(),
    openingNext = false,
    ui = current.ui.copy(
      active = null,
      position = null,
      hasMoreAfterActive = false,
      copyErrors = current.ui.copyErrors + BulkSamplerCopyError(
        claimed.offer.presetName,
        CopyFailed.ConnectionsUnreadable,
      ),
    ),
  ) to null
  is OfferChoices.Read -> {
    val firstChoice = read.choices.firstOrNull { it.isDefault } ?: read.choices.firstOrNull()
    if (firstChoice == null) {
      val dropped = current.ui.droppedNoConnectionIds + current.pending.map { it.presetId }
      current.copy(
        pending = emptyList(),
        openingNext = false,
        ui = current.ui.copy(
          active = null,
          position = null,
          hasMoreAfterActive = false,
          droppedNoConnectionIds = dropped,
        ),
      ) to null
    } else {
      val remaining = current.pending.drop(1)
      val nextShown = current.shownCount + 1
      val offerState = BulkSamplerOffer(
        presetId = claimed.offer.presetId,
        presetName = claimed.offer.presetName,
        samplers = claimed.offer.samplers,
        choices = read.choices,
        picked = firstChoice,
        difference = null,
      )
      current.copy(
        pending = remaining,
        shownCount = nextShown,
        openingNext = false,
        ui = current.ui.copy(
          active = offerState,
          position = SamplerOfferPosition(nextShown, current.totalCount),
          hasMoreAfterActive = remaining.isNotEmpty(),
        ),
      ) to firstChoice
    }
  }
}

internal fun applyChoiceDrop(
  current: QueueSnapshot,
  generation: Long,
  gone: OfferChoice,
): Pair<QueueSnapshot, ChoiceDrop> {
  val offer = current.takeIf { it.generation == generation }?.ui?.active?.takeUnless { it.copying }
    ?: return current to ChoiceDrop.Kept
  val left = offer.choices - gone
  val replacement = if (offer.picked == gone) {
    left.firstOrNull { it.isDefault } ?: left.firstOrNull()
  } else {
    offer.picked
  }
  return when (replacement) {
    null -> {
      val dropped = current.ui.droppedNoConnectionIds + offer.presetId + current.pending.map { it.presetId }
      current.copy(
        pending = emptyList(),
        ui = current.ui.copy(
          active = null,
          position = null,
          hasMoreAfterActive = false,
          droppedNoConnectionIds = dropped,
        ),
      ) to ChoiceDrop.LastOne
    }
    offer.picked -> current.copy(ui = current.ui.copy(active = offer.copy(choices = left))) to ChoiceDrop.Kept
    else -> current.copy(
      ui = current.ui.copy(active = offer.copy(choices = left, picked = replacement, difference = null)),
    ) to ChoiceDrop.Repicked(replacement)
  }
}
