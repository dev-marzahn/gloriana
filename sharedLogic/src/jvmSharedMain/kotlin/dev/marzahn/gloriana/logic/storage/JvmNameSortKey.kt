package dev.marzahn.gloriana.logic.storage

import java.text.Normalizer
import java.util.Locale

private val COMBINING_MARKS = Regex("\\p{Mn}+")

internal actual fun nameSortKey(name: String): String =
  Normalizer.normalize(name.trim(), Normalizer.Form.NFKD)
    .replace(COMBINING_MARKS, "")
    .lowercase(Locale.ROOT)
