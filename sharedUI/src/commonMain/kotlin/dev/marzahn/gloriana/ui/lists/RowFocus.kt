package dev.marzahn.gloriana.ui.lists

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import kotlin.uuid.Uuid

@Composable
fun rememberRowFocus(list: ReorderableList, target: String?, onFocus: () -> Unit): (String) -> Modifier {
  val requester = remember { FocusRequester() }
  val currentOnFocus by rememberUpdatedState(onFocus)
  LaunchedEffect(target) {
    val key = target ?: return@LaunchedEffect
    list.indexOf(key).takeIf { it >= 0 }?.let { list.listState.scrollToItem(it) }
    requester.requestFocus()
    currentOnFocus()
  }
  return { key -> if (key == target) Modifier.focusRequester(requester) else Modifier }
}

const val ADD_ROW_KEY = "add"

fun rowOrAddRowAt(index: Int, ids: List<Uuid>, addRow: String?): String? = ids.getOrNull(index)?.toString() ?: addRow

@Composable
fun <T> rememberFocusAfterDelete(
  listing: Listing<T>,
  identity: RowIdentity<T>,
  focus: DeleteFocus,
  list: ReorderableList,
): (String) -> Modifier {
  val ids = listing.loaded?.map(identity.id)
  val deleted = focus.deleted?.takeIf { gone -> ids != null && gone.isGoneFrom(ids) }
  val target = deleted?.let { gone -> rowOrAddRowAt(gone.index, ids.orEmpty(), ADD_ROW_KEY) }
  return rememberRowFocus(list, target) { deleted?.let(focus.onFocus) }
}
