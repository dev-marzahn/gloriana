package dev.marzahn.gloriana.logic.tavo.objectbox

import java.util.TreeMap

internal class ClaimedRanges {
  private val endsByStart = TreeMap<Long, Long>()

  fun claim(start: Long, length: Long): Boolean {
    val end = start + length
    val nearestBefore = endsByStart.lowerEntry(end)
    if (nearestBefore != null && nearestBefore.value > start) return false
    endsByStart[start] = end
    return true
  }
}
