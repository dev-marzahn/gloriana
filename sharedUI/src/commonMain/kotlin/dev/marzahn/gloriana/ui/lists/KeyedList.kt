package dev.marzahn.gloriana.ui.lists

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

@Stable
open class KeyedList internal constructor(val listState: LazyListState) {
  private var itemKeys: List<Any?> = emptyList()

  internal fun indexOf(key: Any): Int = itemKeys.indexOf(key)

  internal fun listed(keys: List<Any?>) {
    itemKeys = keys
  }
}

@Composable
fun rememberKeyedList(): KeyedList {
  val listState = rememberLazyListState()
  return remember(listState) { KeyedList(listState) }
}

@Composable
fun KeyedColumn(
  list: KeyedList,
  contentPadding: PaddingValues,
  modifier: Modifier = Modifier,
  content: LazyListScope.() -> Unit,
) {
  LazyColumn(modifier, state = list.listState, contentPadding = contentPadding) {
    val keys = KeyRecordingScope(this)
    keys.content()
    list.listed(keys.keys)
  }
}
