package dev.marzahn.gloriana.logic.lorebook.activation

import dev.marzahn.gloriana.logic.lorebook.LorebookEntryFields
import dev.marzahn.gloriana.logic.lorebook.ScanSource
import kotlin.uuid.Uuid

private data class ScanReach(val depth: Int?, val alsoScans: Set<ScanSource>)

internal class ScanMatching(private val scan: LoreScan, private val reading: KeyReading) {
  private val recursed = mutableListOf<String>()
  private val scanTexts = HashMap<ScanReach, String>()
  private val matchers = HashMap<Uuid, KeyMatcher>()
  private val failures = LinkedHashMap<Pair<Uuid, String>, FailedKey>()

  val failedKeys: List<FailedKey> get() = failures.values.toList()

  suspend fun matchedKeys(candidate: Candidate): List<String>? = matcherFor(candidate).matchedKeys()

  suspend fun score(candidate: Candidate): Int = matcherFor(candidate).score()

  fun alsoScan(recursedText: String) {
    scanTexts.clear()
    matchers.clear()
    recursed += recursedText
  }

  private suspend fun matcherFor(candidate: Candidate): KeyMatcher = matchers.getOrPut(candidate.id) {
    KeyMatcher(candidate.fields, scanTextFor(candidate.fields), reading) { key, failure ->
      val failedKey = candidate.id to key
      if (failedKey !in failures) {
        failures[failedKey] = FailedKey(candidate.name, candidate.lorebookName, key, failure)
      }
    }
  }

  private suspend fun scanTextFor(fields: LorebookEntryFields): String {
    val reach = ScanReach(fields.scanDepth, fields.alsoScans)
    return scanTexts.getOrPut(reach) { scan.text(reach.depth, reach.alsoScans, recursed) }
  }
}
