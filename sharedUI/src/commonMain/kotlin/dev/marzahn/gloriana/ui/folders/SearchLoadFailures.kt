package dev.marzahn.gloriana.ui.folders

import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems

internal val LazyPagingItems<*>.failedBeforeItsRows: Boolean
  get() = loadState.refresh is LoadState.Error || loadState.prepend is LoadState.Error

internal val LazyPagingItems<*>.failedAfterItsRows: Boolean
  get() = loadState.append is LoadState.Error
