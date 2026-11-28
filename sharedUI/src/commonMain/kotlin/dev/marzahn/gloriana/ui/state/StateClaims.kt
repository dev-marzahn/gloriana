package dev.marzahn.gloriana.ui.state

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

internal inline fun <S, T> MutableStateFlow<S>.updateAndClaim(change: (S) -> Pair<S, T>): T {
  while (true) {
    val before = value
    val (after, claimed) = change(before)
    if (compareAndSet(before, after)) return claimed
  }
}

interface StateCell<S> {
  val value: S

  val values: Flow<S>

  fun <R : Any> claim(change: (S) -> Pair<S, R>?): R?
}

fun <S> MutableStateFlow<S>.asCell(): StateCell<S> = object : StateCell<S> {
  override val value: S get() = this@asCell.value

  override val values: Flow<S> = this@asCell

  override fun <R : Any> claim(change: (S) -> Pair<S, R>?): R? =
    updateAndClaim { current -> change(current) ?: (current to null) }
}

fun <S, P> StateCell<S>.part(of: (S) -> P, with: (S, P) -> S): StateCell<P> = object : StateCell<P> {
  override val value: P get() = of(this@part.value)

  override val values: Flow<P> = this@part.values.map(of).distinctUntilChanged()

  override fun <R : Any> claim(change: (P) -> Pair<P, R>?): R? = this@part.claim { whole ->
    change(of(whole))?.let { (part, claimed) -> with(whole, part) to claimed }
  }
}

@OptIn(ExperimentalCoroutinesApi::class)
fun <K, S> StateFlow<K>.switchingCell(cellOf: (K) -> StateCell<S>): StateCell<S> = object : StateCell<S> {
  override val value: S get() = cellOf(this@switchingCell.value).value

  override val values: Flow<S> = this@switchingCell.flatMapLatest { cellOf(it).values }

  override fun <R : Any> claim(change: (S) -> Pair<S, R>?): R? = cellOf(this@switchingCell.value).claim(change)
}

fun <S> StateCell<S>.update(change: (S) -> S) {
  claim { current -> change(current) to Unit }
}
