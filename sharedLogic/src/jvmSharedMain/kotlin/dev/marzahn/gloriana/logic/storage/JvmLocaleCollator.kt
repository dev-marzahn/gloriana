package dev.marzahn.gloriana.logic.storage

import java.text.Collator

actual fun localeNameComparator(): Comparator<String> {
  val collator = Collator.getInstance()
  return Comparator { a, b -> collator.compare(a, b) }
}
