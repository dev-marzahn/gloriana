package dev.marzahn.gloriana.logic.regexscripts

import dev.marzahn.gloriana.logic.regexscripts.storage.RegexScript

class RegexPass(
  private val placement: RegexPlacement,
  private val mode: RegexRunMode,
  private val depth: Int? = null,
) {
  fun runs(script: RegexScript): Boolean =
    script.findRegex.isNotEmpty() && matchesMode(script) && (depth == null || matchesDepth(script, depth))

  private fun matchesMode(script: RegexScript): Boolean =
    if (mode == RegexRunMode.Summarisation) {
      script.runsOnSummarisation
    } else {
      script.runsInChat && placement.code in script.placement && mode in script.timing.modes
    }

  private fun matchesDepth(script: RegexScript, depth: Int): Boolean {
    val min = script.minDepth
    val max = script.maxDepth
    val aboveMin = min == null || min < -1 || depth >= min
    val belowMax = max == null || max < 0 || depth <= max
    return aboveMin && belowMax
  }
}
