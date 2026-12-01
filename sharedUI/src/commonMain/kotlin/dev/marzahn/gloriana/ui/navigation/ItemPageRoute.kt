package dev.marzahn.gloriana.ui.navigation

import androidx.navigation3.runtime.NavKey

interface EditedItem

interface ItemPageRoute : NavKey {
  val edited: EditedItem
}

internal sealed interface DraftKey {
  data class Page(val route: NavKey) : DraftKey

  data class Item(val edited: EditedItem) : DraftKey
}

internal fun NavKey.draftKey(): DraftKey = when (this) {
  is ItemPageRoute -> DraftKey.Item(edited)
  else -> DraftKey.Page(this)
}

fun NavKey.editsSameDraftAs(other: NavKey): Boolean = draftKey() == other.draftKey()
