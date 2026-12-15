package dev.marzahn.gloriana.logic.storage

import kotlin.uuid.Uuid

internal expect fun localeNameComparator(): Comparator<String>

internal fun <T> nameThenIdComparator(
  nameOf: (T) -> String,
  idOf: (T) -> Uuid,
  nameComparator: Comparator<String> = localeNameComparator(),
): Comparator<T> = Comparator { a, b ->
  val nameA = nameOf(a)
  val nameB = nameOf(b)
  nameComparator.compare(nameA, nameB)
    .takeIf { it != 0 }
    ?: nameA.compareTo(nameB).takeIf { it != 0 }
    ?: idOf(a).toString().compareTo(idOf(b).toString())
}
