package dev.marzahn.gloriana.ui.itempages

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

@OptIn(ExperimentalCoroutinesApi::class)
fun <S, K : Any, P> Flow<S>.newPageUntilSaved(
  savedAs: (S) -> K?,
  savedPage: (K) -> Flow<P>,
  newPage: (S) -> P,
): Flow<P> = flatMapLatest { session -> savedAs(session)?.let(savedPage) ?: flowOf(newPage(session)) }
