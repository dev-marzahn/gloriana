package dev.marzahn.gloriana.ui.bulkimport

import dev.marzahn.gloriana.logic.app.ApplicationScope
import dev.marzahn.gloriana.logic.app.failingAs
import dev.marzahn.gloriana.logic.bulkimport.QueuedSamplerOffer
import dev.marzahn.gloriana.logic.connection.ConnectionLookup
import dev.marzahn.gloriana.logic.connection.ConnectionRepository
import dev.marzahn.gloriana.logic.connection.SamplersUpdateResult
import dev.marzahn.gloriana.logic.presets.DifferenceResult
import dev.marzahn.gloriana.logic.presets.SamplerOffer
import dev.marzahn.gloriana.ui.messages.AppMessage
import dev.marzahn.gloriana.ui.messages.AppMessages
import dev.marzahn.gloriana.ui.presets.CopyFailed
import dev.marzahn.gloriana.ui.presets.CopyFailure
import dev.marzahn.gloriana.ui.presets.OfferChoice
import dev.marzahn.gloriana.ui.presets.OfferChoiceReads
import dev.marzahn.gloriana.ui.presets.OfferChoices
import dev.marzahn.gloriana.ui.resources.Res
import dev.marzahn.gloriana.ui.resources.samplers_copied
import dev.marzahn.gloriana.ui.state.updateAndClaim
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getPluralString

internal class BulkSamplerOfferQueue(
  connections: ConnectionRepository,
  connectionLookup: ConnectionLookup,
  private val offers: SamplerOffer,
  private val messages: AppMessages,
  private val scope: ApplicationScope,
) {
  private val choiceReads = OfferChoiceReads(connections, connectionLookup)
  private val snapshot = MutableStateFlow(QueueSnapshot())

  val settled: Flow<Boolean> = snapshot.map { it.pending.isEmpty() && it.ui.active == null }.distinctUntilChanged()

  val state: Flow<BulkSamplerQueueState> = snapshot.map { it.ui }.distinctUntilChanged()

  val currentState: BulkSamplerQueueState get() = snapshot.value.ui

  fun clear() {
    snapshot.update { current ->
      current.copy(
        pending = emptyList(),
        totalCount = 0,
        shownCount = 0,
        openingNext = false,
        generation = current.generation + 1,
        ui = BulkSamplerQueueState(),
      )
    }
  }

  fun enqueue(offers: List<QueuedSamplerOffer>) {
    val action = snapshot.updateAndClaim { current ->
      val nextGen = current.generation + 1
      val next = current.copy(
        pending = offers,
        totalCount = offers.size,
        shownCount = 0,
        openingNext = false,
        generation = nextGen,
        ui = BulkSamplerQueueState(),
      )
      val nextAction = when {
        offers.isEmpty() -> EnqueueAction.None
        current.pageVisible -> EnqueueAction.OpenNext(nextGen)
        else -> EnqueueAction.CheckConnections(nextGen)
      }
      next to nextAction
    }
    when (action) {
      EnqueueAction.None -> Unit
      is EnqueueAction.OpenNext -> scope.launch { openNext(action.generation) }
      is EnqueueAction.CheckConnections -> scope.launch { checkConnectionsAvailable(action.generation) }
    }
  }

  fun onPageShown(shown: Boolean) {
    val generationToOpen = snapshot.updateAndClaim { current ->
      val next = current.copy(pageVisible = shown)
      val ready = shown && next.pending.isNotEmpty() && next.ui.active == null && !next.openingNext
      next to next.generation.takeIf { ready }
    }
    if (generationToOpen != null) {
      scope.launch { openNext(generationToOpen) }
    }
  }

  fun pick(choice: OfferChoice) {
    val generation = snapshot.updateAndClaim { current ->
      val active = current.ui.active?.takeUnless { it.copying } ?: return@updateAndClaim current to null
      current.copy(
        ui = current.ui.copy(active = active.copy(picked = choice, difference = null)),
      ) to current.generation
    } ?: return
    scope.launch { findDifference(generation, choice) }
  }

  fun decline() {
    val generation = snapshot.updateAndClaim { current ->
      if (current.ui.active?.takeUnless { it.copying } == null) return@updateAndClaim current to null
      current.copy(
        ui = current.ui.copy(active = null, position = null, hasMoreAfterActive = false),
      ) to current.generation
    } ?: return
    scope.launch { openNext(generation) }
  }

  fun skipRest() {
    snapshot.update { current ->
      if (current.ui.active?.copying == true) {
        current
      } else {
        current.copy(
          pending = emptyList(),
          openingNext = false,
          generation = current.generation + 1,
          ui = current.ui.copy(active = null, position = null, hasMoreAfterActive = false),
        )
      }
    }
  }

  fun copy() {
    val claimed = snapshot.updateAndClaim { current ->
      val active = current.ui.active?.takeUnless { it.copying } ?: return@updateAndClaim current to null
      val difference = active.difference ?: return@updateAndClaim current to null
      current.copy(
        ui = current.ui.copy(active = active.copy(copying = true)),
      ) to ClaimedCopy(current.generation, active, difference)
    } ?: return
    scope.launch {
      val result = offers.copy(claimed.difference.connectionId, claimed.difference.changes)
      val failure = when (result) {
        SamplersUpdateResult.Updated, SamplersUpdateResult.Unchanged -> null
        SamplersUpdateResult.StorageFull -> CopyFailure.Storage
        SamplersUpdateResult.Gone -> CopyFailure.ConnectionDeleted
        SamplersUpdateResult.Unreadable, SamplersUpdateResult.Failed, is SamplersUpdateResult.Refused ->
          CopyFailure.Other
      }
      if (result == SamplersUpdateResult.Updated) {
        val count = claimed.difference.changes.size
        messages.show(
          AppMessage(getPluralString(Res.plurals.samplers_copied, count, count, claimed.offer.picked.name)),
        )
      }
      val shouldAdvance = snapshot.updateAndClaim { current ->
        if (current.generation != claimed.generation) return@updateAndClaim current to false
        val nextErrors = if (failure != null) {
          current.ui.copyErrors + BulkSamplerCopyError(
            claimed.offer.presetName,
            CopyFailed.OnConnection(failure, claimed.offer.picked.name),
          )
        } else {
          current.ui.copyErrors
        }
        current.copy(
          ui = current.ui.copy(active = null, position = null, hasMoreAfterActive = false, copyErrors = nextErrors),
        ) to true
      }
      if (shouldAdvance) openNext(claimed.generation)
    }
  }

  private suspend fun checkConnectionsAvailable(generation: Long) {
    when (val read = choiceReads.read()) {
      is OfferChoices.Read -> if (read.choices.isEmpty()) {
        snapshot.update { current ->
          if (current.generation != generation) {
            current
          } else {
            val dropped = current.ui.droppedNoConnectionIds + current.pending.map { it.presetId }
            current.copy(
              pending = emptyList(),
              ui = current.ui.copy(droppedNoConnectionIds = dropped),
            )
          }
        }
      }
      OfferChoices.Unreadable -> Unit
    }
  }

  private suspend fun openNext(expectedGeneration: Long) {
    val claimed = snapshot.updateAndClaim { current ->
      val nextOffer = current.pending.firstOrNull()
      val canOpen = current.generation == expectedGeneration &&
        !current.openingNext &&
        current.ui.active == null &&
        current.pageVisible &&
        nextOffer != null
      if (!canOpen) {
        current to null
      } else {
        current.copy(openingNext = true) to ClaimedOpen(current.generation, nextOffer)
      }
    } ?: return

    var applied = false
    try {
      val read = choiceReads.read()
      val openedChoice = snapshot.updateAndClaim { current ->
        if (current.generation != claimed.generation) {
          current to null
        } else {
          applyOpenChoices(current, claimed, read)
        }
      }
      applied = true
      if (openedChoice != null) {
        findDifference(claimed.generation, openedChoice)
      }
    } finally {
      if (!applied) {
        snapshot.update { current ->
          if (current.generation == claimed.generation) current.copy(openingNext = false) else current
        }
      }
    }
  }

  private suspend fun findDifference(generation: Long, choice: OfferChoice) {
    val samplers = snapshot.value.takeIf { it.generation == generation }?.ui?.active?.samplers ?: return
    val found = failingAs(DifferenceResult.Unreadable) { offers.difference(samplers, choice.id) }
    when (found) {
      is DifferenceResult.Found -> snapshot.update { current ->
        val offer = current.ui.active?.takeIf { current.generation == generation && it.picked == choice && !it.copying }
        if (offer != null) {
          current.copy(ui = current.ui.copy(active = offer.copy(difference = found.difference)))
        } else {
          current
        }
      }
      DifferenceResult.ConnectionGone -> withoutChoice(generation, choice)
      DifferenceResult.Unreadable -> {
        val closed = snapshot.updateAndClaim { current ->
          val offer = current.ui.active?.takeIf {
            current.generation == generation && !it.copying && it.picked == choice
          }
          if (offer == null) {
            current to false
          } else {
            current.copy(
              ui = current.ui.copy(
                active = null,
                position = null,
                hasMoreAfterActive = false,
                copyErrors = current.ui.copyErrors + BulkSamplerCopyError(
                  offer.presetName,
                  CopyFailed.OnConnection(CopyFailure.Other, offer.picked.name),
                ),
              ),
            ) to true
          }
        }
        if (closed) openNext(generation)
      }
    }
  }

  private suspend fun withoutChoice(generation: Long, gone: OfferChoice) {
    val next = snapshot.updateAndClaim { current -> applyChoiceDrop(current, generation, gone) }
    when (next) {
      ChoiceDrop.LastOne, ChoiceDrop.Kept -> Unit
      is ChoiceDrop.Repicked -> findDifference(generation, next.choice)
    }
  }
}
