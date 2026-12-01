package dev.marzahn.gloriana.ui.state

sealed interface SaveStart<out T, out R> {
  data class Started<T>(val draft: T) : SaveStart<T, Nothing>

  data class Refused<R>(val reason: R) : SaveStart<Nothing, R>
}

inline fun <T, R> SaveStart<T, R>?.refusalOrWrite(write: (T) -> Unit): R? = when (this) {
  is SaveStart.Started -> {
    write(draft)
    null
  }
  is SaveStart.Refused -> reason
  null -> null
}

class UnsavedSaves<S, T : Any>(
  private val cell: StateCell<S>,
  private val unsavedIn: (S) -> UnsavedCopy<T>?,
  private val withUnsaved: (S, UnsavedCopy<T>) -> S,
) {
  fun start(ready: (S, UnsavedCopy<T>) -> Boolean, started: (S) -> S = { it }): T? = cell.claim { current ->
    val unsaved = unsavedIn(current)?.takeIf { ready(current, it) } ?: return@claim null
    savingStarted(current, unsaved, started) to unsaved.draft
  }

  fun <R : Any> startUnless(
    ready: (S, UnsavedCopy<T>) -> Boolean,
    refusal: (T) -> R?,
    refused: (S, R) -> S,
    started: (S) -> S = { it },
  ): SaveStart<T, R>? = startPrepared(
    ready,
    prepare = { unsaved -> refusal(unsaved.draft)?.let { SaveStart.Refused(it) } ?: SaveStart.Started(unsaved.draft) },
    refused,
    started,
  )

  fun <D : Any, R : Any> startPrepared(
    ready: (S, UnsavedCopy<T>) -> Boolean,
    prepare: (UnsavedCopy<T>) -> SaveStart<D, R>,
    refused: (S, R) -> S,
    started: (S) -> S = { it },
  ): SaveStart<D, R>? = cell.claim { current ->
    val unsaved = unsavedIn(current)?.takeIf { ready(current, it) } ?: return@claim null
    when (val start = prepare(unsaved)) {
      is SaveStart.Started -> savingStarted(current, unsaved, started) to start
      is SaveStart.Refused -> refused(current, start.reason) to start
    }
  }

  private fun savingStarted(current: S, unsaved: UnsavedCopy<T>, started: (S) -> S): S =
    started(withUnsaved(current, unsaved.savingStarted()))

  fun saved(written: T, then: (S) -> S = { it }) {
    finish({ then(it) to Unit }) { it.saved(written) }
  }

  fun notSaved(then: (S) -> S = { it }) {
    notSavedReturning { then(it) to Unit }
  }

  fun <R : Any> notSavedReturning(then: (S) -> Pair<S, R>): R? = finish(then) { it.notSaved() }

  private fun <R : Any> finish(then: (S) -> Pair<S, R>, change: (UnsavedCopy<T>) -> UnsavedCopy<T>): R? =
    cell.claim { current ->
      unsavedIn(current)?.takeIf { it.isSaving }?.let { then(withUnsaved(current, change(it))) }
    }
}
