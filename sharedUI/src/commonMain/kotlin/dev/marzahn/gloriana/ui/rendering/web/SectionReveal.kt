package dev.marzahn.gloriana.ui.rendering.web

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private val SNAPSHOT_WAIT_TIMEOUT: Duration = 2_000.milliseconds

internal enum class RevealOutcome { Publish, TimedOut, Superseded }

internal class SectionReveal(
  val coordinated: Boolean = true,
  private val scope: CoroutineScope? = null,
  private val timeout: Duration = SNAPSHOT_WAIT_TIMEOUT,
  private val timerContext: CoroutineContext = EmptyCoroutineContext,
) {
  var current: Generation? = null
    private set

  fun begin(onPublish: () -> Unit = {}): Generation? {
    if (!coordinated) {
      onPublish()
      return null
    }
    current?.finish(RevealOutcome.Superseded)
    return Generation(this, onPublish).also { current = it }
  }

  fun seal(generation: Generation) {
    if (current === generation) generation.seal()
  }

  fun cancelCurrent() {
    current?.finish(RevealOutcome.Superseded)
  }

  internal fun scheduleTimeout(generation: Generation): Job? {
    val hostScope = scope ?: return null
    return hostScope.launch {
      withContext(timerContext) { delay(timeout) }
      generation.finish(RevealOutcome.TimedOut)
    }
  }

  internal fun finished(generation: Generation) {
    if (current === generation) current = null
  }

  internal class Generation(
    private val owner: SectionReveal,
    private val onPublish: () -> Unit,
  ) {
    private sealed interface State {
      class Open : State {
        var sealed: Boolean = false
        val pending = mutableSetOf<RevealTicket>()
        val lives = mutableSetOf<LiveReveal>()
        val releaseListeners = mutableListOf<(RevealOutcome) -> Unit>()
        var timeoutJob: Job? = null
      }

      class Finished(val outcome: RevealOutcome) : State
    }

    private var state: State = State.Open()
    private val snapshotsReady = CompletableDeferred<RevealOutcome>()

    val isCompleted: Boolean get() = state is State.Finished
    internal val outcomeOrPublish: RevealOutcome
      get() = (state as? State.Finished)?.outcome ?: RevealOutcome.Publish

    fun joinSnapshot(): RevealTicket {
      val ticket = RevealTicket(this)
      (state as? State.Open)?.pending?.add(ticket)
      return ticket
    }

    fun claimLive(): LiveReveal {
      val live = LiveReveal(this)
      (state as? State.Open)?.lives?.add(live)
      return live
    }

    fun seal() {
      val open = state as? State.Open ?: return
      if (open.sealed) return
      open.sealed = true
      advance(open)
      if (state === open) open.timeoutJob = owner.scheduleTimeout(this)
    }

    internal suspend fun awaitRelease(
      ticket: RevealTicket,
      onRelease: (RevealOutcome) -> Unit,
    ) {
      val open = state as? State.Open
      if (open == null) {
        onRelease(outcomeOrPublish)
        return
      }
      suspendCancellableCoroutine { continuation ->
        val listener: (RevealOutcome) -> Unit = { outcome ->
          onRelease(outcome)
          if (continuation.isActive) continuation.resume(Unit)
        }
        open.releaseListeners += listener
        continuation.invokeOnCancellation { open.releaseListeners.remove(listener) }
        leaveSnapshot(ticket)
      }
    }

    internal fun cancelSnapshot(ticket: RevealTicket): RevealOutcome {
      leaveSnapshot(ticket)
      return outcomeOrPublish
    }

    internal suspend fun awaitSnapshots(): RevealOutcome = snapshotsReady.await()

    internal fun leaveLive(live: LiveReveal) {
      val open = state as? State.Open ?: return
      if (open.lives.remove(live)) advance(open)
    }

    private fun leaveSnapshot(ticket: RevealTicket) {
      val open = state as? State.Open ?: return
      if (open.pending.remove(ticket)) advance(open)
    }

    private fun advance(open: State.Open) {
      if (!open.sealed || open.pending.isNotEmpty()) return
      snapshotsReady.complete(RevealOutcome.Publish)
      if (open.lives.isEmpty()) finish(RevealOutcome.Publish)
    }

    internal fun finish(outcome: RevealOutcome) {
      val open = state as? State.Open ?: return
      state = State.Finished(outcome)
      open.timeoutJob?.cancel()
      snapshotsReady.complete(outcome)
      if (outcome != RevealOutcome.Superseded) onPublish()
      val listeners = open.releaseListeners.toList()
      open.releaseListeners.clear()
      listeners.forEach { it(outcome) }
      owner.finished(this)
    }
  }

  companion object {
    val Immediate = SectionReveal(coordinated = false)
  }
}

internal class RevealTicket(private val generation: SectionReveal.Generation) {
  private var done = false

  suspend fun awaitReveal(onReveal: (RevealOutcome) -> Unit) {
    if (done) {
      onReveal(RevealOutcome.Superseded)
      return
    }
    done = true
    generation.awaitRelease(this, onReveal)
  }

  suspend fun awaitOrCancel(ready: Boolean, onReveal: (RevealOutcome) -> Unit) {
    if (ready) awaitReveal(onReveal) else onReveal(cancel())
  }

  fun cancel(): RevealOutcome {
    if (done) return generation.outcomeOrPublish
    done = true
    return generation.cancelSnapshot(this)
  }
}

internal class LiveReveal(private val generation: SectionReveal.Generation) {
  private var done = false

  suspend fun awaitSnapshotsReady(): RevealOutcome = generation.awaitSnapshots()

  fun release() = leave()

  fun cancel() = leave()

  private fun leave() {
    if (done) return
    done = true
    generation.leaveLive(this)
  }
}
