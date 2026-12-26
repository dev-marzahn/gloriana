package dev.marzahn.gloriana.ui.text

import java.util.Locale

actual fun movedToPlace(format: String, name: String, place: Int, count: Int): String =
  format.format(Locale.getDefault(Locale.Category.FORMAT), name, place, count)
