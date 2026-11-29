package dev.marzahn.gloriana.ui.lists

import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable

internal class KeyRecordingScope(private val scope: LazyListScope) : LazyListScope by scope {
  val keys = mutableListOf<Any?>()

  override fun item(key: Any?, contentType: Any?, content: @Composable LazyItemScope.() -> Unit) {
    keys += key
    scope.item(key, contentType, content)
  }

  override fun items(
    count: Int,
    key: ((index: Int) -> Any)?,
    contentType: (index: Int) -> Any?,
    itemContent: @Composable LazyItemScope.(index: Int) -> Unit,
  ) {
    repeat(count) { keys += key?.invoke(it) }
    scope.items(count, key, contentType, itemContent)
  }

  override fun stickyHeader(key: Any?, contentType: Any?, content: @Composable LazyItemScope.(Int) -> Unit) {
    keys += key
    scope.stickyHeader(key, contentType, content)
  }
}
